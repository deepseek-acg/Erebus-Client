package dev.erebus.client.module.combat.pot;

import java.util.List;

/**
 * Which full hotbar slot Auto Pot borrows for a potion: the one you use least. Weapons are never on offer, whatever the
 * counts say. With nothing counted yet every slot is as good, and then the ones that keep you alive go last.
 */
public final class BorrowedSlot {
    private BorrowedSlot() {
    }

    /**
     * One hotbar slot that may be borrowed.
     *
     * @param slot     0 to 8
     * @param use      how much its item has been used
     * @param inHand   it's the slot you hold now
     * @param lifeline a golden apple or a pearl: what you reach for when things go wrong
     */
    public record Offer(int slot, double use, boolean inHand, boolean lifeline) {
    }

    /** The slot to borrow, or -1 when there is none on offer. */
    public static int pick(List<Offer> offers) {
        Offer best = null;
        for (Offer o : offers) if (best == null || better(o, best)) best = o;
        return best == null ? -1 : best.slot();
    }

    /** The slot in hand comes last, then the most used, then a lifeline; of a tie, the later slot wins. */
    private static boolean better(Offer a, Offer b) {
        if (a.inHand() != b.inHand()) return b.inHand();
        if (a.use() != b.use()) return a.use() < b.use();
        if (a.lifeline() != b.lifeline()) return b.lifeline();
        return a.slot() > b.slot();
    }
}
