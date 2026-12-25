package dev.erebus.client.input;

/**
 * A hotbar slot a module owes the player but can't pick yet, because it was switched off from a menu and number keys
 * don't work there. It is picked once the menu closes, unless the slot in hand has changed by then.
 */
final class SlotReturn {
    private int slot = -1;
    private int from = -1;

    /** Owes {@code slot}, for as long as {@code from} stays the slot in hand. */
    void owe(int slot, int from) {
        this.slot = slot;
        this.from = from;
    }

    /** The slot to pick now, or -1. Asked once per tick, with {@code selected} -1 when there is no player. */
    int due(boolean inScreen, int selected) {
        if (slot < 0) return -1;
        boolean stillOwed = selected >= 0 && selected == from;
        if (stillOwed && inScreen) return -1;
        int back = stillOwed ? slot : -1;
        slot = -1;
        return back;
    }
}
