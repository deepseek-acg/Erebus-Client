package dev.erebus.client.module.combat.pot;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BorrowedSlotTest {
    private static BorrowedSlot.Offer offer(int slot, double use) {
        return new BorrowedSlot.Offer(slot, use, false, false);
    }

    @Test
    void theLeastUsedSlotIsBorrowed() {
        assertEquals(5, BorrowedSlot.pick(List.of(offer(2, 9), offer(5, 1.2), offer(8, 3))));
    }

    @Test
    void withNoDataALifelineIsKept() {
        assertEquals(3, BorrowedSlot.pick(List.of(offer(3, 0), new BorrowedSlot.Offer(7, 0, false, true))));
    }

    @Test
    void aLifelineYouNeverTouchStillGoesBeforeSomethingYouUse() {
        assertEquals(7, BorrowedSlot.pick(List.of(offer(3, 6), new BorrowedSlot.Offer(7, 0, false, true))));
    }

    @Test
    void theSlotInHandIsTheLastResort() {
        assertEquals(4, BorrowedSlot.pick(List.of(new BorrowedSlot.Offer(1, 0, true, false), offer(4, 50))));
        assertEquals(1, BorrowedSlot.pick(List.of(new BorrowedSlot.Offer(1, 9, true, false))));
    }

    @Test
    void nothingOnOfferBorrowsNothing() {
        assertEquals(-1, BorrowedSlot.pick(List.of()));
    }
}
