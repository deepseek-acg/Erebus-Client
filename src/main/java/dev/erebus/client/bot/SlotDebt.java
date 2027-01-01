package dev.erebus.client.bot;

/**
 * When the {@link Toss} puts the sword back after another module took the hands with the pearl in them. That module may
 * never touch the hotbar (Auto Totem working in the inventory doesn't), and with a pearl in hand nothing would fight.
 */
final class SlotDebt {
    enum Act {WAIT, PAY, FORGET}

    private SlotDebt() {
    }

    /**
     * What to do this tick.
     *
     * @param selected    the slot in hand
     * @param pearl       the slot picked for the pearl, or -1 when none was
     * @param handsFree   no module has the hands
     * @param pressQueued a click or slot key is still to be read, and would go out with the other item
     */
    static Act next(int selected, int pearl, boolean handsFree, boolean screenOpen, boolean pressQueued) {
        if (pearl < 0 || selected != pearl) return Act.FORGET;
        return handsFree && !screenOpen && !pressQueued ? Act.PAY : Act.WAIT;
    }
}
