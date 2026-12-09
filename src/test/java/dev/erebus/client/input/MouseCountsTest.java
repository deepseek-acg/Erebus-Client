package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: whole mouse counts, the fraction kept for the next frame, and the last count forced onto the target. */
class MouseCountsTest {
    private static final double PER_COUNT = 0.15; // degrees per count at the default sensitivity

    @Test
    void aCountAndItsFractionAreSplitBetweenFrames() {
        MouseCounts.Step step = MouseCounts.step(1.6, 0, 5, 0, PER_COUNT);
        assertEquals(2, step.x());
        assertEquals(-0.4, step.carryX(), 1e-9);
    }

    @Test
    void theCarryIsAddedToTheNextFrameUntilItMakesACount() {
        MouseCounts.Step first = MouseCounts.step(0.5, 0, 5, 0, PER_COUNT);
        assertEquals(0, first.x(), "half a count is not a count yet");
        assertEquals(0.5, first.carryX(), 1e-9);
        MouseCounts.Step second = MouseCounts.step(0.5 + first.carryX(), 0, 4.9, 0, PER_COUNT);
        assertEquals(1, second.x(), "the two halves make one count");
        assertEquals(0, second.carryX(), 1e-9);
    }

    @Test
    void theLastFractionOfACountIsForcedOntoTheTarget() {
        MouseCounts.Step step = MouseCounts.step(0.2, 0, 0.2, 0, PER_COUNT);
        assertEquals(1, step.x());
        assertEquals(0, step.carryX(), 1e-9);
    }

    @Test
    void anAxisAlreadyOnTargetDoesNotBankItsSidewaysBow() {
        // a pure pitch turn with the curve bowing the path sideways: the yaw error is zero, so no yaw count may be
        // saved up for later (it used to fire as a jump once the camera next had to turn)
        MouseCounts.Step step = MouseCounts.step(40, -8, 0, 14, PER_COUNT);
        assertEquals(0, step.x());
        assertEquals(0, step.carryX(), 1e-9);
        assertEquals(-8, step.y());
        assertEquals(0, step.carryY(), 1e-9);
    }

    @Test
    void aSmallRemainderIsKeptWhileTheAxisStillHasWayToGo() {
        MouseCounts.Step tiny = MouseCounts.step(0.3, 0, 0.2, 0, PER_COUNT);
        assertEquals(1, tiny.x(), "too far to stay, so one count lands on it");
        assertEquals(0, tiny.carryX(), 1e-9);
        MouseCounts.Step big = MouseCounts.step(2.3, 0, 30, 0, PER_COUNT);
        assertEquals(2, big.x());
        assertEquals(0.3, big.carryX(), 1e-9);
    }

    @Test
    void bothDirectionsWork() {
        MouseCounts.Step step = MouseCounts.step(-1.6, 0.6, -5, 2, PER_COUNT);
        assertEquals(-2, step.x());
        assertEquals(0.4, step.carryX(), 1e-9);
        assertEquals(1, step.y(), "0.6 rounds to one count");
        assertEquals(-0.4, step.carryY(), 1e-9);
    }

    @Test
    void aCountTurnsAsTheGameTurnsIt() {
        // the default sensitivity (0.5): (0.5 * 0.6F + 0.2F)^3 * 8, as a float, times 0.15F (MouseHandler.turnPlayer,
        // Entity.turn)
        double s = 0.5 * 0.6F + 0.2F;
        assertEquals((float) (s * s * s * 8.0) * 0.15F, MouseCounts.degreesPerCount(0.5, false), 0);
        assertEquals(0.15, MouseCounts.degreesPerCount(0.5, false), 1e-6);
        assertEquals(0.15 / 8, MouseCounts.degreesPerCount(0.5, true), 1e-6, "a spyglass leaves out the 8");
        // the slider's ends: 0.2^3 * 8 * 0.15 and 0.8^3 * 8 * 0.15
        assertEquals(0.0096, MouseCounts.degreesPerCount(0, false), 1e-6);
        assertEquals(0.6144, MouseCounts.degreesPerCount(1, false), 1e-6);
    }
}
