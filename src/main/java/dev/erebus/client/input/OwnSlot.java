package dev.erebus.client.input;

/**
 * Tells the hotbar slot the player chose from the ones modules pick for a click or a throw, so the player's comes back
 * afterwards. Given the slot in hand each tick and every pick; knows nothing of the game.
 */
final class OwnSlot {
    private int pickedSlot = -1;
    private int playerSlot = -1;
    /**
     * Whether the slot of the last pick has been in hand at every tick since. Once the player had another one it is
     * theirs again, also when they come back to it: a swap back to their sword, then their own 3 and 1, leaves the 1
     * as theirs, not the 3.
     */
    private boolean pickInHand;
    /**
     * The slot that was in hand when the last pick was made, until the game has handled its key; -1 after. Whose slot
     * that is was settled then: it differs from the pick only because the key still waits, and counting it as the
     * player's made an aura's crystal theirs when another module asked in the same tick.
     */
    private int waitingFrom = -1;

    /**
     * Starts a tick.
     *
     * @param keyQueued a hotbar key is still to be handled, such as that of a pick made since the last tick
     */
    void tick(int sel, boolean keyQueued) {
        if (!keyQueued || sel != waitingFrom) waitingFrom = -1;
        if (waitingFrom < 0 && sel >= 0 && sel != pickedSlot) pickInHand = false;
        note(sel);
    }

    /** A module picks {@code slot} while {@code sel} is in hand. */
    void pick(int sel, int slot) {
        note(sel);
        pickedSlot = slot;
        pickInHand = true;
        waitingFrom = sel;
    }

    /** Notes the slot in hand as the player's when it did not come from a pick. */
    private void note(int sel) {
        if (sel < 0 || sel == waitingFrom) return;
        if (sel != pickedSlot || !pickInHand) playerSlot = sel;
    }

    /** The last slot the player had themselves; the one in hand when none is known yet. */
    int slot(int sel) {
        note(sel);
        return playerSlot >= 0 ? playerSlot : sel;
    }

    /** Whether the slot in hand is one a module picked, and the player hasn't changed it since. */
    boolean picked(int sel) {
        return pickInHand && sel == pickedSlot;
    }

    /** The slot of the last pick, -1 before any. */
    int lastPick() {
        return pickedSlot;
    }
}
