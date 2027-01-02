package dev.erebus.client.bot;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.combat.pearl.PearlAim.Throw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/**
 * Throws one pearl: takes the hands, turns to the throw, clicks, and gives the sword back a tick later. All of it is
 * simulated real input. {@link TossTurn} decides when the click goes out and when to give up.
 *
 * <p>It has to tick after the modules. {@link InputSim#beginTick} tells a module's pick from the player's by what is in
 * hand when the modules' tick begins, and a slot key pressed before that isn't read yet: the pearl would count as the
 * player's own slot, and Auto Totem and Anti D-Tap would go back to it.
 *
 * <p>A module that takes the hands meanwhile keeps them and the hotbar, and the throw is over. If it lets go with the
 * pearl still in hand, the sword comes back then ({@link HandLoan}).
 */
public final class Toss {
    /** Quick, as every tick of turning is one in which both move on, and with hardly any bow. */
    private static final MouseSim.Profile TURN = new MouseSim.Profile(3000, 800, 30, 0.04f, 0, 0, 1e9f);

    /** Knows where a view throws to. */
    public interface Check {
        /** Whether the landing will do when the pearl is clicked with this view now, and not with the planned one. */
        boolean willDo(Throw planned, float yaw, float pitch);
    }

    private enum Stage {
        IDLE,
        /** Turning, with the pearl on its way into the hand. */
        AIM,
        /** Clicked. The slot waits for the next tick: the game reads slot keys first and would use the sword. */
        THROWN,
        /** Over, but another module had the hands: the sword is still to come back. */
        OWES
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final TossTurn turn = new TossTurn(() -> mc.player == null ? 0 : mc.player.tickCount);
    private final HandLoan hands = new HandLoan(this);
    private final Check check;
    private Stage stage = Stage.IDLE;
    /** The number of the turn asked for last ({@link MouseSim#asked}). */
    private int asked;

    /** @param check asked before a click, as the view is hardly ever exactly the planned one */
    public Toss(Check check) {
        this.check = check;
    }

    /**
     * Begins a throw: from the next tick on {@link #tick} has to be called every tick while {@link #busy}.
     *
     * @return false when it can't be thrown now, and then nothing was touched
     */
    public boolean start(Throw t) {
        if (!canStart() || !turn.begin()) return false;
        hands.take();
        stage = Stage.AIM;
        aim(t);
        hands.pick(pearlSlot());
        return true;
    }

    /** Whether a throw could begin now, to know before working one out. */
    public boolean canStart() {
        LocalPlayer p = mc.player;
        if (busy() || p == null || !p.isAlive() || mc.gui.screen() != null || p.isUsingItem() || !HandLoan.free(p)) {
            return false;
        }
        int slot = pearlSlot();
        return slot >= 0 && !p.getCooldowns().isOnCooldown(p.getInventory().getItem(slot)) && !turn.resting();
    }

    /**
     * Once a client tick, after the modules' and before the game's own.
     *
     * @param latest the throw worked out again from where both are now; null when it is no longer a good one. Once it
     *               is thrown or given up this doesn't matter any more
     * @return true on the tick it throws
     */
    public boolean tick(@Nullable Throw latest) {
        if (stage == Stage.OWES) settle();
        else if (stage == Stage.THROWN) end();
        if (stage != Stage.AIM) return false;
        LocalPlayer p = mc.player;
        int slot = pearlSlot();
        if (p == null || latest == null || slot < 0) {
            turn.giveUp();
            end();
            return false;
        }
        TossTurn.Act act = turn.next(ready(p), Mth.wrapDegrees(latest.yaw() - p.getYRot()),
                latest.pitch() - p.getXRot(), () -> check.willDo(latest, p.getYRot(), p.getXRot()),
                !InputLock.lost(this), mc.gui.screen() != null);
        if (act == TossTurn.Act.THROW) {
            if (InputSim.use()) {
                stage = Stage.THROWN;
                stopTurn(); // the camera only moves between ticks, so the click still goes out with this view
                return true;
            }
            act = turn.giveUp(); // the use key has no bind
        }
        if (act == TossTurn.Act.GIVE_UP) {
            end();
            return false;
        }
        aim(latest);
        hands.pick(slot);
        return false;
    }

    /** Whether a throw is under way or the sword is still to come back, a tick after the click at the earliest. */
    public boolean busy() {
        return stage != Stage.IDLE;
    }

    /**
     * Ends it at once and gives back what it may: a slot another module has the hands on stays as it is. A click the
     * game hasn't read yet is taken back too.
     */
    public void drop() {
        if (!busy()) return;
        if (stage == Stage.OWES) settle();
        else end();
        stage = Stage.IDLE;
    }

    /** The throw is over, one way or another. */
    private void end() {
        boolean lost = InputLock.lost(this);
        if (!lost) {
            if (stage == Stage.THROWN) HandLoan.unpress(mc.options.keyUse);
            hands.giveSlotBack();
        }
        stopTurn();
        InputLock.release(this);
        stage = lost ? Stage.OWES : Stage.IDLE;
        if (lost) settle(); // it may have let go already
    }

    /** Brings the sword back once whoever took the hands is done with them, or forgets it. */
    private void settle() {
        if (hands.settle()) stage = Stage.IDLE;
    }

    /** Whether a use click now would throw the pearl, and not do something else or nothing. */
    private boolean ready(LocalPlayer p) {
        ItemStack hand = p.getMainHandItem();
        return hand.is(Items.ENDER_PEARL) && !p.getCooldowns().isOnCooldown(hand) && !p.isUsingItem()
                && !p.isHandsBusy() && !mc.gameMode.isDestroying() && !InputSim.clickOrSlotQueued()
                && !HandLoan.clickTaken();
    }

    private void aim(Throw t) {
        MouseSim.aim(t.yaw(), t.pitch(), TURN, true);
        asked = MouseSim.asked();
    }

    /** Stops the turn if it is still the one asked for here: any other call for one since then has a later number. */
    private void stopTurn() {
        if (MouseSim.active() && MouseSim.asked() == asked) MouseSim.stop();
    }

    private int pearlSlot() {
        return HandLoan.slotOf(s -> s.is(Items.ENDER_PEARL), InputSim.selectedSlot(), -1);
    }
}
