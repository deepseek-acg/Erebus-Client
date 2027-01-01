package dev.erebus.client.bot;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.module.combat.AutoPearl;
import dev.erebus.client.module.combat.CrystalAura;
import dev.erebus.client.module.combat.pearl.PearlAim.Throw;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Throws one pearl: takes the hands, turns to the throw, clicks, and gives the sword back a tick later. All of it is
 * simulated real input. {@link TossTurn} decides when the click goes out and when to give up.
 *
 * <p>It has to tick after the modules. {@link InputSim#beginTick} tells a module's pick from the player's by what is in
 * hand when the modules' tick begins, and a slot key pressed before that isn't read yet: the pearl would count as the
 * player's own slot, and Auto Totem and Anti D-Tap would go back to it.
 *
 * <p>A module that takes the hands meanwhile keeps them and the hotbar, and the throw is over. If it lets go with the
 * pearl still in hand, the sword comes back then ({@link SlotDebt}).
 */
public final class Toss {
    /** Quick, as every tick of turning is one in which both move on, and with hardly any bow. */
    private static final MouseSim.Profile TURN = new MouseSim.Profile(3000, 800, 30, 0.04f, 0, 0, 1e9f);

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
    private Stage stage = Stage.IDLE;
    /** The hotbar slot picked for the pearl, -1 before that, and the one that was held when it began. */
    private int picked, before;
    /** The number of the turn asked for last ({@link MouseSim#asked}). */
    private int asked;

    /**
     * Begins a throw: from the next tick on {@link #tick} has to be called every tick while {@link #busy}.
     *
     * @return false when it can't be thrown now, and then nothing was touched
     */
    public boolean start(Throw t) {
        if (!canStart() || !turn.begin()) return false;
        picked = -1;
        before = InputSim.slotToGiveBack(InputLock.heldByOther(this));
        InputLock.take(this);
        stage = Stage.AIM;
        aim(t);
        pick(pearlSlot());
        return true;
    }

    /** Whether a throw could begin now, to know before working one out. */
    public boolean canStart() {
        LocalPlayer p = mc.player;
        if (busy() || p == null || !p.isAlive() || mc.gui.screen() != null || p.isUsingItem() || !handsFree(p)) {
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
                latest.pitch() - p.getXRot(), latest.pitch(), !InputLock.lost(this), mc.gui.screen() != null);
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
        pick(slot);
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
            if (stage == Stage.THROWN) unpress(mc.options.keyUse);
            giveSlotBack();
        }
        stopTurn();
        InputLock.release(this);
        stage = lost ? Stage.OWES : Stage.IDLE;
        if (lost) settle(); // it may have let go already
    }

    /** Brings the sword back once whoever took the hands is done with them, or forgets it. */
    private void settle() {
        SlotDebt.Act act = SlotDebt.next(InputSim.selectedSlot(), picked, InputLock.holder() == null,
                mc.gui.screen() != null, InputSim.clickOrSlotQueued());
        if (act == SlotDebt.Act.WAIT) return;
        if (act == SlotDebt.Act.PAY) InputSim.returnSlot(swordSlot());
        stage = Stage.IDLE;
    }

    /**
     * Whether the hands may be taken: free ones, or Crystal Aura's, which waits for them. Whatever else holds them is
     * better not cut off in the middle, Auto Totem and Anti D-Tap above all.
     */
    private static boolean handsFree(LocalPlayer p) {
        // Anti D-Tap keeps its totem in hand without the lock after another module had the hands
        if (p.getMainHandItem().is(Items.TOTEM_OF_UNDYING)) return false;
        return InputLock.holder() == null || InputLock.holder() instanceof CrystalAura;
    }

    /** Whether a use click now would throw the pearl, and not do something else or nothing. */
    private boolean ready(LocalPlayer p) {
        ItemStack hand = p.getMainHandItem();
        return hand.is(Items.ENDER_PEARL) && !p.getCooldowns().isOnCooldown(hand) && !p.isUsingItem()
                && !p.isHandsBusy() && !mc.gameMode.isDestroying() && !InputSim.clickOrSlotQueued()
                && !clickTaken();
    }

    /**
     * Whether what is under the crosshair takes the click for itself. A crystal doesn't, and in a crystal fight there
     * often is one.
     */
    private static boolean clickTaken() {
        boolean crystal = Crosshair.current() instanceof EntityHitResult e && e.getEntity() instanceof EndCrystal;
        return !crystal && AutoPearl.clickTaken();
    }

    private void aim(Throw t) {
        MouseSim.aim(TossTurn.yaw(t.yaw(), t.pitch(), mc.player.getYRot()), t.pitch(), TURN, true);
        asked = MouseSim.asked();
    }

    /** Stops the turn if it is still the one asked for here: any other call for one since then has a later number. */
    private void stopTurn() {
        if (MouseSim.active() && MouseSim.asked() == asked) MouseSim.stop();
    }

    /**
     * Puts the pearl in hand. Not while a press is still to be read: a module may have clicked this very tick, before
     * the hands were taken from it, and that click would throw the pearl wherever we look.
     */
    private void pick(int pearl) {
        if (InputSim.selectedSlot() != pearl && InputSim.clickOrSlotQueued()) return;
        InputSim.selectSlot(pearl);
        picked = pearl;
    }

    /** Back to the sword, unless something else than the pearl was picked meanwhile. */
    private void giveSlotBack() {
        if (picked < 0) return;
        if (InputSim.selectedSlot() != picked) {
            unpress(mc.options.keyHotbarSlots[picked]); // pressed on this tick, so not in hand yet
        } else if (!InputSim.slotKeyQueued()) {
            InputSim.returnSlot(swordSlot());
        }
    }

    private static void unpress(KeyMapping key) {
        ((KeyMappingAccess) key).erebus$setClickCount(0);
    }

    /** The slot held before, or a sword's when that one was something else: a module's crystal, say. */
    private int swordSlot() {
        return slotOf(s -> s.is(ItemTags.SWORDS), before, before);
    }

    private int pearlSlot() {
        return slotOf(s -> s.is(Items.ENDER_PEARL), InputSim.selectedSlot(), -1);
    }

    /** A hotbar slot with such an item, {@code first} if it has one, or {@code none}. */
    private int slotOf(Predicate<ItemStack> wanted, int first, int none) {
        if (mc.player == null) return none;
        if (wanted.test(mc.player.getInventory().getItem(first))) return first;
        for (int i = 0; i < 9; i++) if (wanted.test(mc.player.getInventory().getItem(i))) return i;
        return none;
    }
}
