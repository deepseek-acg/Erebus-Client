package dev.erebus.client.module.combat.trap;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Auto Web's and Auto Lava's sense of a likely catch and a good moment, and Anti Fire's sense of the upper hand. */
class TrapMathTest {
    private static final double W = TrapMath.HALF_WIDTH;

    @Test
    void standingInTheCellIsNearCertain() {
        assertTrue(TrapMath.chance(10.5, 20.5, 0, 0, W, 10, 20, 6, 6) > 0.95);
    }

    @Test
    void standingInTheNextCellIsALongShot() {
        double c = TrapMath.chance(11.5, 20.5, 0, 0, W, 10, 20, 6, 6);
        assertTrue(c < 0.35, "chance " + c);
    }

    @Test
    void runningIntoTheCellCounts() {
        // two blocks short of it, coming at it at a walk: they are in it a few ticks after it is placed
        double c = TrapMath.chance(10.5, 18.5, 0, 0.25, W, 10, 20, 4, 6);
        assertTrue(c > 0.8, "chance " + c);
    }

    @Test
    void sprintingPastDoesNot() {
        double c = TrapMath.chance(10.5, 17.5, 0.28, 0, W, 10, 20, 4, 6);
        assertEquals(0, c, 1e-9);
    }

    @Test
    void theFasterTheyMoveTheLessSureTheCellUnderThemIs() {
        // where a strafing player is headed, against the same player standing there
        double still = TrapMath.chance(10.5, 20.5, 0, 0, W, 10, 20, 8, 0);
        double strafing = TrapMath.chance(10.5 - 0.2 * 8, 20.5, 0.2, 0, W, 10, 20, 8, 0);
        assertTrue(strafing < still, strafing + " < " + still);
    }

    @Test
    void leadAddsTurnPingAndSmoothing() {
        assertEquals(6, TrapMath.leadTicks(90, 900, 100)); // 2 ticks of turn, 2 of ping, 2 of smoothing
        assertEquals(2, TrapMath.leadTicks(0, 900, 0));
    }

    @Test
    void closingIsSpeedTowardsYou() {
        // you are 4 blocks south (+z) of them
        assertEquals(0.25, TrapMath.closing(0, 4, 0, 0.25), 1e-9);
        assertEquals(-0.25, TrapMath.closing(0, 4, 0, -0.25), 1e-9);
        assertEquals(0, TrapMath.closing(0, 4, 0.25, 0), 1e-9);
        assertTrue(TrapMath.retreating(0, 4, 0, 0.2, 0.1));
    }

    @Test
    void rushingNeedsReachButNoHit() {
        assertTrue(TrapMath.rushing(4, 0.2, 0.15, 5));
        assertFalse(TrapMath.rushing(1.8, 0.2, 0.15, 5), "already in hitting range");
        assertFalse(TrapMath.rushing(5.5, 0.2, 0.15, 5), "past the range");
        assertFalse(TrapMath.rushing(4, 0.05, 0.15, 5), "strolling");
    }

    @Test
    void upperHand() {
        assertTrue(TrapMath.ahead(18, 12, 4));
        assertFalse(TrapMath.ahead(14, 12, 4));
        assertTrue(TrapMath.comboing(100, 95, 80, 15), "hit them, they haven't hit back");
        assertFalse(TrapMath.comboing(100, 95, 97, 15), "they hit back");
        assertFalse(TrapMath.comboing(100, 70, 20, 15), "too long ago");
    }

    @Test
    void lavaKeepsFurtherWhenAboveOrInTheNether() {
        assertEquals(2.5, TrapMath.lavaKeep(2.5, 0, false), 1e-9);
        assertEquals(2.5, TrapMath.lavaKeep(2.5, -2, false), 1e-9);
        assertEquals(4.5, TrapMath.lavaKeep(2.5, 2, false), 1e-9);
        assertEquals(3.75, TrapMath.lavaKeep(2.5, 0, true), 1e-9);
    }

    @Test
    void furtherFromYouIsBetterUpToAHitsReach() {
        assertTrue(TrapMath.preference(0.8, 3, 0) > TrapMath.preference(0.8, 1, 0));
        assertEquals(TrapMath.preference(0.8, 3, 0), TrapMath.preference(0.8, 5, 0), 1e-9);
        // a much likelier cell still wins over a further one
        assertTrue(TrapMath.preference(0.95, 1, 0) > TrapMath.preference(0.75, 3, 0));
        assertTrue(TrapMath.preference(0.8, 2, 0) > TrapMath.preference(0.8, 2, 1), "feet before the cell above");
    }

    @Test
    void flatDistanceToACell() {
        assertEquals(0, TrapMath.flatDistance(10.5, 20.5, 10, 20), 1e-9);
        assertEquals(1.5, TrapMath.flatDistance(12.5, 20.5, 10, 20), 1e-9);
        assertEquals(Math.hypot(1, 1), TrapMath.flatDistance(9, 19, 10, 20), 1e-9);
    }
}
