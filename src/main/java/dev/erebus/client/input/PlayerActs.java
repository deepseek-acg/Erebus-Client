package dev.erebus.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.BlockItem;

/**
 * Counts what the player does by hand while playing: switching hotbar slots (a number key for another slot, or the
 * scroll wheel moving the selection) and pressing the attack key. A module's own input never counts: its slot picks
 * ({@link InputSim#selectSlot}) and clicks ({@link InputSim#click}) go through the key bindings directly, never through
 * the keyboard or the mouse handler, and a press it does route through the mouse handler is marked as simulated.
 *
 * <p>A module that has taken the hands (Auto Shield holding the shield up, say) reads this to see the player reaching
 * for something else, a pearl to get away or a hit of their own, and to step aside instead of fighting them for it.
 */
public final class PlayerActs {
    private static int slots;
    private static int attacks;
    /** Hotbar slot picks by hand, per slot (0-8): the least used slot is borrowed for Turtle Master. */
    private static final int[] SLOT_USES = new int[9];

    private PlayerActs() {
    }

    /** Called by the input mixins when the player presses a hotbar key for another slot or scrolls the selection. */
    public static void noteSlot(int slot) {
        slots++;
        if (slot >= 0 && slot < SLOT_USES.length) SLOT_USES[slot]++;
    }

    /** How many times the player picked each hotbar slot by hand (0-8), as a copy. */
    public static int[] slotUses() {
        return SLOT_USES.clone();
    }

    /** Called by the input mixins when the player presses the attack key in game. */
    public static void noteAttack() {
        if (InputSim.simulating()) return;
        attacks++;
    }

    /** How many slot switches the player has tried so far; a module compares it with the count it saw last. */
    public static int slots() {
        return slots;
    }

    /** How many times the player has pressed the attack key so far, the same way. */
    public static int attacks() {
        return attacks;
    }

    /**
     * What the player's own hands are busy with right now, or null: breaking a block, or placing blocks with the use
     * key held. A slot change or a turn of the camera then costs them the block, or the bridge they stand on, so a
     * module with something that can wait asks this first.
     */
    public static String work() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null || mc.gui.screen() != null) return null;
        if (mc.gameMode.isDestroying() && InputSim.heldPhysically(mc.options.keyAttack)) return "mining";
        boolean blocks = mc.player.getMainHandItem().getItem() instanceof BlockItem
                || mc.player.getOffhandItem().getItem() instanceof BlockItem;
        return blocks && InputSim.heldPhysically(mc.options.keyUse) && !mc.player.isUsingItem() ? "building" : null;
    }

    /** Tells one module, once a tick, whether the player reached for the hotbar or hit since it last asked. */
    public static final class Watch {
        private int seenSlots, seenAttacks;
        private boolean picked, attacked;

        /** Forgets everything up to now. */
        public void reset() {
            poll();
            picked = attacked = false;
        }

        /** Reads what happened since the last poll. */
        public void poll() {
            picked = slots != seenSlots;
            attacked = attacks != seenAttacks;
            seenSlots = slots;
            seenAttacks = attacks;
        }

        /** The player picked another hotbar slot (their number key may only be handled later this tick). */
        public boolean picked() {
            return picked;
        }

        /** The player pressed the attack key. */
        public boolean attacked() {
            return attacked;
        }
    }
}
