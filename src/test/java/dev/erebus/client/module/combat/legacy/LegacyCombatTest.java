package dev.erebus.client.module.combat.legacy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyCombatTest {
    @Test
    void aNormalHitIsHeldOnlyInYourOwnWindow() {
        assertTrue(LegacyCombat.holdsNormalHit(true, 5, 2, false, true, false));
        assertFalse(LegacyCombat.holdsNormalHit(true, 5, 2, false, false, false)); // fire or someone else
        assertFalse(LegacyCombat.holdsNormalHit(true, 2, 2, false, true, false)); // the click arrives as it ends
        assertFalse(LegacyCombat.holdsNormalHit(true, 5, 2, true, true, false)); // a crit beats your normal hit
        assertTrue(LegacyCombat.holdsNormalHit(true, 5, 2, true, true, true)); // equal crits: the second is ignored
        assertFalse(LegacyCombat.holdsNormalHit(false, 5, 2, false, true, false)); // not a modern rule
    }

    @Test
    void aLegacyTapFollowsOnlyAHitThatCanLand() {
        assertFalse(LegacyCombat.tapsAfterHit(true, 5, 2, false, true, false)); // your equal normal hit is ignored
        assertTrue(LegacyCombat.tapsAfterHit(true, 5, 2, false, false, false)); // fire or someone else: it can land
        assertTrue(LegacyCombat.tapsAfterHit(true, 2, 2, false, true, false)); // window ends by arrival
        assertTrue(LegacyCombat.tapsAfterHit(true, 5, 2, true, true, false)); // a crit beats your normal hit
        assertFalse(LegacyCombat.tapsAfterHit(true, 5, 2, true, true, true)); // equal crits: no reset
        assertTrue(LegacyCombat.tapsAfterHit(false, 5, 2, false, true, false));
    }

    @Test
    void theLegacyPingRoundsDownSoTheEdgeClickIsNeverEarly() {
        assertEquals(0, LegacyCombat.pingTicks(0));
        assertEquals(1, LegacyCombat.pingTicks(99)); // one tick, not two: an early click is wasted
        assertEquals(2, LegacyCombat.pingTicks(100));
        assertEquals(0, LegacyCombat.pingTicks(-1)); // nothing measured: no guess, so the click is never early
        // with 99 ms, two ticks left of the window is still held and one is the edge that lands
        assertTrue(LegacyCombat.holdsNormalHit(true, 2, LegacyCombat.pingTicks(99), false, true, false));
        assertFalse(LegacyCombat.holdsNormalHit(true, 1, LegacyCombat.pingTicks(99), false, true, false));
    }

    @Test
    void countsTheTicksUntilAHitCountsAgain() {
        assertEquals(10, LegacyCombat.ticksToOpen(10, 0));
        assertEquals(1, LegacyCombat.ticksToOpen(1, 0)); // still one tick of it when a click now arrives
        assertEquals(0, LegacyCombat.ticksToOpen(0, 0));
        assertEquals(6, LegacyCombat.ticksToOpen(8, 2)); // a click takes two ticks of round trip off what you see
        assertEquals(0, LegacyCombat.ticksToOpen(2, 2)); // arrives as the window ends
        // your hit is out and the answer isn't back: count from the hit itself
        assertEquals(10, LegacyCombat.ticksToOpenAfterHit(0));
        assertEquals(7, LegacyCombat.ticksToOpenAfterHit(3));
        assertEquals(0, LegacyCombat.ticksToOpenAfterHit(12));
    }

    @Test
    void legacyPotPvpKeepsGoingUnderAttack() {
        assertTrue(LegacyCombat.potsUnderPressure(true));
        assertFalse(LegacyCombat.potsUnderPressure(false));
    }
}
