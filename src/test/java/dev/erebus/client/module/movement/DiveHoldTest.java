package dev.erebus.client.module.movement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiveHoldTest {
    private static final double EYE = 1.62;

    /** The effort for a fall from rest at height {@code up} over flat ground at 0, with someone standing at {@code x}. */
    private static double effort(double up, double vx, double x, double standsAt, double runs, DiveHold.Sight sight) {
        return DiveHold.effort(new DiveHold.Fall(0, up + EYE, 0, vx, 0, 0, 0.08, 0, EYE, 0, 0),
                new DiveHold.Mark(x, standsAt, 0, 0.3, 1.8, runs, 0), 3, sight);
    }

    private static double effort(double up, double x) {
        return effort(up, 0, x, 0, 0, (ex, ey, ez) -> true);
    }

    @Test
    void someoneRightUnderTheFallTakesNoSteering() {
        assertEquals(0, effort(25, 1));
        assertEquals(0, effort(10, 2));
    }

    @Test
    void theFurtherToTheSideTheMoreSteering() {
        double near = effort(25, 4), far = effort(25, 6);
        assertTrue(near > 0 && near < far, near + " " + far);
        assertTrue(near <= DiveHold.EASY, "four to the side from 25 up is easy: " + near);
        assertTrue(effort(25, 15) > 1, "fifteen to the side is out of the question");
        assertTrue(effort(50, 6) <= DiveHold.EASY, "a longer fall leaves more time to steer");
    }

    @Test
    void aFallGoingAwayFromThemCannotBeTurnedRound() {
        assertTrue(effort(6, 2) <= 1);
        assertTrue(effort(6, -0.6, 4, 0, 0, (ex, ey, ez) -> true) > 1);
    }

    @Test
    void someoneRunningOffIsOutOfReachWhenTheFallIsNotQuickEnough() {
        assertTrue(effort(25, 0, 5, 0, 0, (ex, ey, ez) -> true) <= 1);
        assertTrue(effort(25, 0, 5, 0, 0.28, (ex, ey, ez) -> true) > 1);
    }

    @Test
    void someoneUnderTheFloorCannotBeHit() {
        assertEquals(Double.POSITIVE_INFINITY, effort(50, 0, 2, -9, 0, (ex, ey, ez) -> true));
        // within three blocks of the eye, but with the floor in between
        assertEquals(Double.POSITIVE_INFINITY, effort(50, 0, 0, -2.5, 0, (ex, ey, ez) -> false));
    }

    @Test
    void aFallTooShortForASmashIsNoChance() {
        assertEquals(Double.POSITIVE_INFINITY, effort(1.2, 0));
    }

    @Test
    void theKeysHeldNowChangeWhatIsLeftToSteer() {
        DiveHold.Mark o = new DiveHold.Mark(6, 0, 0, 0.3, 1.8, 0, 0);
        double[] e = new double[3];
        for (int i = 0; i < 3; i++) {
            e[i] = DiveHold.effort(new DiveHold.Fall(0, 25 + EYE, 0, 0, 0, 0, 0.08, 0, EYE, 0.026 * (i - 1), 0), o, 3,
                    (ex, ey, ez) -> true);
        }
        assertTrue(e[0] > 1, "holding the key away from them");
        assertTrue(e[1] > 0 && e[1] <= 1, "no key");
        assertEquals(0, e[2], "holding the key at them gets there");
    }

    @Test
    void steeringTowardsThemCounts() {
        assertTrue(DiveHold.towards(0.02, 0, 5, 1));
        assertFalse(DiveHold.towards(-0.02, 0, 5, 1), "backing away");
        assertFalse(DiveHold.towards(0, 0.02, 5, 1), "going past them");
        assertFalse(DiveHold.towards(0, 0, 5, 1), "no key held");
    }

    @Test
    void someoneBelowIsInReachAsFarAsTheFallCanBeSteered() {
        assertTrue(DiveHold.within(2.9, 1), "right under the fall");
        assertFalse(DiveHold.within(4, 5), "no time left to get over there");
        assertTrue(DiveHold.within(6, 25), "a long fall can be steered over");
        assertFalse(DiveHold.within(20, 40), "too far for any fall seen here");
        assertFalse(DiveHold.within(0, 0), "already level with them");
        assertTrue(DiveHold.steer(20) > DiveHold.steer(10));
    }

    @Test
    void aCatchWaitsOnlyWhileItsTurnStillFits() {
        assertEquals(5, DiveHold.spare(12, 4));
        assertEquals(0, DiveHold.spare(4 + DiveHold.CLICK_SPARE, 4), "the last tick there is");
        assertEquals(0, DiveHold.spare(2, 4), "late already: now");
    }
}
