package dev.erebus.client.module.movement.elytra;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure: the pitch that holds a height. The point of the law is that it never spends more nose-up than the speed can
 * pay for — the old "point at the height" law climbed at 40°, spent the speed and then sank into the ground.
 */
class AltitudeControlTest {
    private static final double MAX_PITCH = 40;
    private static final double AIR = 24;
    private static final double CRUISE = 30;

    @Test
    void levelTargetLevelNose() {
        assertEquals(0, new AltitudeControl().pitch(0, 0, CRUISE, MAX_PITCH, AIR, 0), 1e-9);
    }

    @Test
    void noseUpIsPaidForOutOfSpeed() {
        double at25 = new AltitudeControl().pitch(24, 0, 25, 80, AIR, 0);
        assertEquals(-AltitudeControl.climbLimit(25), at25, 1e-9, "asks for 28 degrees, gets the 9 that 25 m/s can pay for");
        assertTrue(at25 > -28, "and that is not the 28 it wanted");
        double at40 = new AltitudeControl().pitch(24, 0, 40, 80, AIR, 0);
        assertTrue(at40 > -22, "at 40 m/s the 12 m/s climb it wants is 17 degrees, under the limit: " + at40);
        double slow = new AltitudeControl().pitch(40, 0, 10, MAX_PITCH, AIR, 0);
        assertEquals(0, slow, 1e-9, "at 10 m/s there is nothing to climb with: level, not nose-up");
        assertTrue(new AltitudeControl().pitch(40, 0, 15, MAX_PITCH, AIR, 0) >= 0, "still no nose-up below 16 m/s");
        assertTrue(new AltitudeControl().pitch(40, 0, 20, MAX_PITCH, AIR, 0) < 0, "20 m/s can climb a little");
    }

    @Test
    void aClimbAlreadyGoingIsNotAskedForAgain() {
        double climbing = new AltitudeControl().pitch(0, 10, CRUISE, MAX_PITCH, AIR, 0);
        double still = new AltitudeControl().pitch(0, 0, CRUISE, MAX_PITCH, AIR, 0);
        assertTrue(climbing > still, "already climbing at 10 m/s: level off or nose down, not more up");
        assertTrue(climbing > 0, "it should give some of the climb back");
    }

    @Test
    void neverDivesAtTheGroundWhenItIsClose() {
        assertEquals(6, new AltitudeControl().pitch(-60, 0, CRUISE, MAX_PITCH, 5, 0), 1e-9, "5 blocks up: at most 6 down");
        assertEquals(6, new AltitudeControl().pitch(-60, 0, CRUISE, MAX_PITCH, 11, 0), 1e-9);
        assertTrue(new AltitudeControl().pitch(-60, 0, CRUISE, MAX_PITCH, 13, 0) > 10, "with air it may descend");
    }

    @Test
    void trimTiltsButNeverBeyondTheLimit() {
        assertEquals(5, new AltitudeControl().pitch(0, 0, CRUISE, MAX_PITCH, AIR, 5), 1e-9, "positive trim is nose-down");
        assertEquals(-5, new AltitudeControl().pitch(0, 0, CRUISE, MAX_PITCH, AIR, -5), 1e-9);
        assertEquals(MAX_PITCH, new AltitudeControl().pitch(0, 0, CRUISE, MAX_PITCH, AIR, 50), 1e-9);
        assertEquals(-30, new AltitudeControl().pitch(0, 0, CRUISE, 30, AIR, -50), 1e-9, "a tighter limit wins");
        assertEquals(15, new AltitudeControl().pitch(0, 0, CRUISE, 15, AIR, 20), 1e-9);
    }

    @Test
    void aHeightItHasBeenHoldingForALongTimeIsHeldHarder() {
        AltitudeControl c = new AltitudeControl();
        double first = c.pitch(4, 0, CRUISE, MAX_PITCH, AIR, 0);
        double later = first;
        for (int i = 0; i < 400; i++) later = c.pitch(4, 0, CRUISE, MAX_PITCH, AIR, 0);
        assertTrue(later < first - 3, "the last few blocks are worth more after a while: " + first + " -> " + later);
        c.reset();
        assertEquals(first, c.pitch(4, 0, CRUISE, MAX_PITCH, AIR, 0), 1e-9, "reset forgets it");
    }

    @Test
    void theApproachEasesDownToTheEnd() {
        double start = AltitudeControl.approachStart(24);
        assertEquals(192, start, 1e-9);
        assertEquals(88, AltitudeControl.approachHeight(24, 64, 500), 1e-9, "far from the end: the full height");
        assertEquals(88, AltitudeControl.approachHeight(24, 64, start), 1e-9, "the approach starts here");
        double mid = AltitudeControl.approachHeight(24, 64, start / 2);
        assertTrue(mid < 88 && mid > 66, "halfway down the slope: " + mid);
        assertEquals(66, AltitudeControl.approachHeight(24, 64, 0), 1e-9, "two blocks over the end");
        assertEquals(66, AltitudeControl.approachHeight(24, 64, -20), 1e-9, "never below it");
        assertEquals(34, AltitudeControl.approachHeight(2, 32, 0), 1e-9, "a low clearance still lands on the ground");
    }

    @Test
    void aBadHeightNeverSteersTheNose() {
        AltitudeControl c = new AltitudeControl();
        assertEquals(0, c.pitch(Double.NaN, 0, 30, MAX_PITCH, AIR, 0), 1e-9);
        assertEquals(0, c.pitch(10, Double.POSITIVE_INFINITY, 30, MAX_PITCH, AIR, 0), 1e-9);
        assertEquals(0, c.pitch(10, 0, 30, MAX_PITCH, Double.NaN, 0), 1e-9);
    }

    @Test
    void theClimbLimitFollowsTheSpeed() {
        assertEquals(0, AltitudeControl.climbLimit(0), 1e-9);
        assertEquals(0, AltitudeControl.climbLimit(16), 1e-9);
        assertEquals(14, AltitudeControl.climbLimit(30), 1e-9);
        assertEquals(22, AltitudeControl.climbLimit(50), 1e-9, "capped");
        assertEquals(22, AltitudeControl.climbLimit(100), 1e-9);
    }
}
