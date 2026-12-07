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
    void aHoldIsLetGoAtItsCap() {
        assertFalse(SelectMath.heldLongEnough(1_000, 1_699, 700));
        assertTrue(SelectMath.heldLongEnough(1_000, 1_700, 700));
    }
}
