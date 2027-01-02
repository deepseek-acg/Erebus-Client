package dev.erebus.client.bot;

/**
 * When a {@link HandLoan} puts the sword back after another module took the hands with the pearl or the apple in them.
 * That module may never touch the hotbar (Auto Totem working in the inventory doesn't), and with anything but the sword
 * in hand nothing would fight.
 */
final class SlotDebt {
    enum Act {WAIT, PAY, FORGET}

    private SlotDebt() {
    }

    /**
     * What to do this tick.
     *
     * @param selected    the slot in hand
     * @param picked      the slot picked for the pearl or the apple, or -1 when none was
     * @param handsFree   no module has the hands
     * @param pressQueued a click or slot key is still to be read, and would go out with the other item
     */
    static Act next(int selected, int picked, boolean handsFree, boolean screenOpen, boolean pressQueued) {
        if (picked < 0 || selected != picked) return Act.FORGET;
        return handsFree && !screenOpen && !pressQueued ? Act.PAY : Act.WAIT;
    }
}
