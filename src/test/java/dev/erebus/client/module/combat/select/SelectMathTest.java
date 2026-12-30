package dev.erebus.client.module.combat.select;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SelectMathTest {
    @Test
    void pingComesOffTheHurtWindowWhenCounted() {
        assertEquals(0, SelectMath.allowance(0, 2, false));
        assertEquals(2, SelectMath.allowance(0, 2, true));
        assertEquals(3, SelectMath.allowance(1, 2, true));
    }

    @Test
    void theHoldEndsOnlyWhenTheWindowFitsInTheRoundTrip() {
        assertFalse(SelectMath.stillHurt(2, 2));
        assertTrue(SelectMath.stillHurt(3, 2));
        assertTrue(SelectMath.stillHurt(10, 0));
    }

    @Test
    void aWindowIsFoundFromItsRemainingTime() {
        assertEquals(94, SelectMath.windowStart(100, 10, 4));
        assertEquals(100, SelectMath.windowStart(100, 10, 10));
        assertEquals(90, SelectMath.windowStart(100, 10, 0)); // just ended: it started a full window ago
    }

    @Test
    void onlyAWindowThatStartsFromOurHitCounts() {
        assertTrue(SelectMath.openedByHit(90, 90, 0, 0));
        assertTrue(SelectMath.openedByHit(92, 90, 2, 2));
        assertFalse(SelectMath.openedByHit(89, 90, 2, 2)); // opened before the hit: fire, a fall, a weak hit
        assertFalse(SelectMath.openedByHit(95, 90, 2, 2)); // too late to be this hit's
    }

    @Test
    void aWindowStillOnItsWayIsWaitedForOnlyWithinThePing() {
        assertTrue(SelectMath.windowOnTheWay(92, 90, 0, 2, 2));
        assertFalse(SelectMath.windowOnTheWay(92, 90, 1, 2, 2)); // already hurt: not ours to wait for
        assertFalse(SelectMath.windowOnTheWay(95, 90, 0, 2, 2));
        assertFalse(SelectMath.windowOnTheWay(89, 90, 0, 2, 2));
    }

    @Test
    void aHitIntoARunningWindowKeepsThatWindow() {
        // your full hit at 90 opened a window that showed at 92 (ping 2); at 96 it has 6 hurt ticks left, more than
        // the round trip: a crit sent now lands inside it and opens nothing, so it stays your window from 90
        assertEquals(90, SelectMath.windowOf(96, 10, 6, 90, 2, 2));
        // the same, against a window something else opened (fire at 93): the hit is in that window, counted from 93
        assertEquals(93, SelectMath.windowOf(96, 10, 7, SelectMath.NO_HIT, 2, 2));
        assertEquals(93, SelectMath.windowOf(96, 10, 7, 80, 2, 2));
    }

    @Test
    void aHitAfterTheWindowOpensItsOwn() {
        // 2 hurt ticks left with a 2-tick round trip: over on the server by the time the click gets there
        assertEquals(100, SelectMath.windowOf(100, 10, 2, 90, 2, 2));
        // nobody hurt, and nothing of yours on its way
        assertEquals(100, SelectMath.windowOf(100, 10, 0, SelectMath.NO_HIT, 2, 2));
        assertEquals(100, SelectMath.windowOf(100, 10, 0, 80, 2, 2));
    }

    @Test
    void aHitBehindOneStillOnItsWayJoinsItsWindow() {
        // your hit at 98 hasn't shown yet (ping 2): one sent at 99 lands in the window that hit is opening
        assertEquals(98, SelectMath.windowOf(99, 10, 0, 98, 2, 2));
        // two in the same tick share it
        assertEquals(98, SelectMath.windowOf(98, 10, 0, 98, 2, 2));
    }

    @Test
    void aHoldIsLetGoAtItsCap() {
        assertFalse(SelectMath.heldLongEnough(1_000, 1_699, 700));
        assertTrue(SelectMath.heldLongEnough(1_000, 1_700, 700));
    }

    /** now 100, windows 10 ticks long, ping 2, slack 2. */
    private static boolean wasted(int hurtTime, int ownTick, boolean ownFull, boolean byOpponent) {
        return SelectMath.wastedInWindow(100, 10, hurtTime, ownTick, ownFull, byOpponent, 2, 2);
    }

    @Test
    void aHitOnSomeoneNotHurtCounts() {
        assertFalse(wasted(0, SelectMath.NO_HIT, false, false));
        assertFalse(wasted(0, 80, true, false));
    }

    @Test
    void aHitIntoYourOwnFullHitsWindowIsWasted() {
        assertTrue(wasted(7, 96, true, true));
        assertTrue(wasted(0, 98, true, false)); // the window is still on its way to you
        assertFalse(wasted(2, 91, true, true)); // over by the time the click gets there
    }

    @Test
    void aFullHitStillLandsOnAWeakOnesWindow() {
        assertFalse(wasted(7, 96, false, true));
        assertFalse(wasted(0, 98, false, false));
    }

    @Test
    void someoneElsesHitWastesItButFireDoesNot() {
        assertTrue(wasted(7, SelectMath.NO_HIT, false, true));
        assertFalse(wasted(7, SelectMath.NO_HIT, false, false));
    }
}
