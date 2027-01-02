package dev.erebus.client.bot;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.PlayerActs;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Eats one golden apple: takes the hands, puts the apple in them, holds the use key until it is eaten, and gives the
 * key and the sword back. All of it is simulated real input. {@link MealPlan} decides when to stop in the middle.
 *
 * <p>It has to tick after the modules, for the reason {@link Toss} has. A module that takes the hands meanwhile keeps
 * them and the hotbar, and the meal is over.
 *
 * <p>The player comes first: a slot they pick stands, and an attack of theirs ends the meal. If the game drops that
 * click, as it does while an item is in use, it goes out a tick later, unless somebody else has the hands by then.
 */
public final class Meal {
    /** Ticks the game may take to begin eating once the key is down: four between two uses without a click. */
    private static final int SLOW_START = 5;
    /** Ticks without a new meal after one: the regeneration may come a tick after the word that it is eaten. */
    private static final int AFTER = 10;
    /** The same after the player reached for something themselves. */
    private static final int YOURS = 30;

    private enum Stage {
        IDLE,
        EATING,
        /** Over, and the player's attack that the meal swallowed is still to go out. */
        OWES_HIT,
        /** Over, but another module had the hands: the sword is still to come back. */
        OWES_SWORD
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final HandLoan hands = new HandLoan(this);
    private final PlayerActs.Watch player = new PlayerActs.Watch();
    private Stage stage = Stage.IDLE;
    /** Ticks since the key went down. */
    private int ticks;
    /** Whether the game has begun to eat: once it has and no longer does, the apple is eaten, or the key was let go. */
    private boolean begun;
    /** When the last meal ended, on the player's own clock, and how long to rest after it. */
    private int endedAt, rest;

    /**
     * Begins to eat: from the next tick on {@link #tick} has to be called every tick while {@link #busy}.
     *
     * @return false when it can't be done now, and then nothing was touched
     */
    public boolean start() {
        if (!canStart()) return false;
        hands.take();
        hands.pick(appleSlot());
        InputSim.setKey(mc.options.keyUse, true);
        InputSim.click(mc.options.keyUse); // a held key alone waits out the game's four ticks between uses
        player.reset();
        ticks = 0;
        begun = false;
        stage = Stage.EATING;
        return true;
    }

    /** Whether a meal could begin now. Not while somebody has the use key down: that would end with our meal. */
    public boolean canStart() {
        LocalPlayer p = mc.player;
        if (busy() || p == null || !p.isAlive() || mc.gui.screen() != null || p.isUsingItem() || p.isHandsBusy()
                || !HandLoan.free(p) || resting(p) || mc.options.keyUse.isDown() || mc.gameMode.isDestroying()
                || InputSim.clickOrSlotQueued()) return false;
        int slot = appleSlot();
        return slot >= 0 && !p.getCooldowns().isOnCooldown(p.getInventory().getItem(slot)) && !HandLoan.clickTaken();
    }

    /**
     * Once a client tick, after the modules' and before the game's own.
     *
     * @param nearest blocks to the opponent
     */
    public void tick(double nearest) {
        switch (stage) {
            case EATING -> eat(nearest);
            case OWES_HIT -> {
                stage = Stage.IDLE;
                if (MealPlan.sendsHit(InputLock.holder() != null, InputSim.clickOrSlotQueued())) {
                    InputSim.click(mc.options.keyAttack);
                }
            }
            case OWES_SWORD -> settle();
            case IDLE -> {
            }
        }
    }

    private void eat(double nearest) {
        LocalPlayer p = mc.player;
        player.poll();
        ticks++;
        boolean eating = p != null && p.isUsingItem();
        begun |= eating;
        boolean lost = InputLock.lost(this);
        if (!lost && player.picked()) {
            end(false, YOURS);
        } else if (!lost && player.attacked()) {
            end(true, YOURS);
            if (MealPlan.owesHit(player.attacked(), eating)) stage = Stage.OWES_HIT;
        } else if (p == null || MealPlan.stop(ticks, nearest, lost, mc.gui.screen() != null)
                || !eating && (begun || ticks > SLOW_START)) {
            end(true, AFTER);
        }
    }

    /** Whether a meal is under way, or something is still to be given back after it. */
    public boolean busy() {
        return stage != Stage.IDLE;
    }

    /** Ends it at once and gives back what it may: a slot another module has the hands on stays as it is. */
    public void drop() {
        if (stage == Stage.EATING) end(true, AFTER);
        else if (stage == Stage.OWES_SWORD) settle();
        stage = Stage.IDLE;
    }

    /**
     * The meal is over, one way or another.
     *
     * @param sword whether the sword comes back; not when the player picked a slot themselves
     */
    private void end(boolean sword, int rest) {
        boolean lost = InputLock.lost(this);
        KeyMapping use = mc.options.keyUse;
        if (!lost && !begun) HandLoan.unpress(use); // our click may still be unread
        // whoever took the hands may have let go of the key already, and then it stays up, also under a finger
        if (!lost || use.isDown()) InputSim.handBack(use);
        if (!lost && sword) hands.giveSlotBack();
        InputLock.release(this);
        if (mc.player != null) endedAt = mc.player.tickCount;
        this.rest = rest;
        stage = lost ? Stage.OWES_SWORD : Stage.IDLE;
        if (lost) settle(); // it may have let go already
    }

    /** Brings the sword back once whoever took the hands is done with them, or forgets it. */
    private void settle() {
        if (hands.settle()) stage = Stage.IDLE;
    }

    /** Whether the last meal ended just now. Over early when the clock starts again from a lower number. */
    private boolean resting(LocalPlayer p) {
        int since = p.tickCount - endedAt;
        return since >= 0 && since <= rest;
    }

    /** A plain apple before an enchanted one, which is worth keeping. */
    private static int appleSlot() {
        int plain = slotOf(Items.GOLDEN_APPLE);
        return plain >= 0 ? plain : slotOf(Items.ENCHANTED_GOLDEN_APPLE);
    }

    private static int slotOf(Item apple) {
        return HandLoan.slotOf(s -> s.is(apple), InputSim.selectedSlot(), -1);
    }
}
