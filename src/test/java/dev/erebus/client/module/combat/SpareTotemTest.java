package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: what Auto Totem fetches in an inventory that's open, and in which order. */
class SpareTotemTest {
    private static final int NONE = SpareTotem.NONE, OFFHAND = SpareTotem.OFFHAND;

    @Test
    void offhandThenKeepSlotThenAntiDTap() {
        assertEquals(OFFHAND, SpareTotem.next(true, 7, 8, 0));
        int tried = 1 << OFFHAND;
        assertEquals(7, SpareTotem.next(false, 7, 8, tried));
        assertEquals(8, SpareTotem.next(false, NONE, 8, tried | 1 << 7));
        assertEquals(NONE, SpareTotem.next(false, NONE, NONE, tried | 1 << 7 | 1 << 8));
    }

    @Test
    void aPopDuringAVisitForTheSpareComesFirst() {
        assertEquals(OFFHAND, SpareTotem.next(true, NONE, 8, 1 << 7));
    }

    @Test
    void nothingIsTriedTwiceInAVisit() {
        assertEquals(NONE, SpareTotem.next(true, 8, 8, 1 << OFFHAND | 1 << 8));
    }

    @Test
    void theSameSlotForBothIsOneSwap() {
        assertEquals(8, SpareTotem.next(false, 8, 8, 1 << OFFHAND));
        assertEquals(NONE, SpareTotem.next(false, 8, 8, 1 << OFFHAND | 1 << 8));
    }
}
