package dev.erebus.client.input;

/**
 * Whose slot is in hand when several modules borrow the hotbar from each other. A module that put a crystal in hand
 * remembers the player's sword. If another one then takes the hands for a totem, the totem is not the player's pick: the
 * sword must not be forgotten for it, and the crystal is not what the totem should be swapped back to.
 */
public final class LentHand {
    private LentHand() {
    }

    /**
     * Whether the slot in hand differs from the one a module picked ({@code ours}, or -1) because of another module,
     * and not because the player picked one.
     *
     * @param heldByOther another module has the hands
     * @param keyQueued   a hotbar key is still to be handled this tick
     * @param modulePick  the slot in hand is one a module picked, and the player hasn't changed it since
     */
    public static boolean lent(int selected, int ours, boolean heldByOther, boolean keyQueued, boolean modulePick) {
        return ours >= 0 && selected != ours && (heldByOther || keyQueued || modulePick);
    }

    /**
     * The slot to swap back to for a module about to pick its own: the player's when the hands were taken from another
     * module, which had its item in them, or a hotbar key is still to be handled ({@code keyQueued}), which is the swap
     * back of one that has just let go; what is in hand when they were free.
     */
    public static int giveBack(boolean taken, boolean keyQueued, int selected, int player) {
        return taken || keyQueued ? player : selected;
    }
}
