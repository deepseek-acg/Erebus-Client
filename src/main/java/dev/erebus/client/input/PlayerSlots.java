package dev.erebus.client.input;

/**
 * Counts the player's own attempts to switch hotbar slots while playing: a number key for another slot pressed on the
 * keyboard, or the scroll wheel moving the selection. A module's slot picks ({@link InputSim#selectSlot}) go through the key bindings
 * directly, never through the keyboard or the wheel, so they are not counted here.
 *
 * <p>A module that has taken the hands (Auto Shield holding the shield up, say) reads this to see the player reaching
 * for something else, a pearl or a wind charge to get away, and to step aside instead of fighting them for the slot.
 */
public final class PlayerSlots {
    private static int count;

    private PlayerSlots() {
    }

    /** Called by the input mixins when the player presses a hotbar key or scrolls the selection in game. */
    public static void note() {
        count++;
    }

    /** How many slot switches the player has tried so far; a module compares it with the count it saw last. */
    public static int count() {
        return count;
    }
}
