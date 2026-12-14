package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeldViewSyncTest {
    @Test
    void baseIsInRangeAndDifferentEachHold() {
        assertEquals(HeldViewSync.BASE_MIN, HeldViewSync.baseSpeed(0), 1e-4);
        assertEquals(HeldViewSync.BASE_MAX, HeldViewSync.baseSpeed(1), 1e-4);
        assertEquals((HeldViewSync.BASE_MIN + HeldViewSync.BASE_MAX) / 2, HeldViewSync.baseSpeed(0.5), 1e-4);
        assertNotEquals(HeldViewSync.baseSpeed(0.2), HeldViewSync.baseSpeed(0.8), "each hold gets its own base");
        assertEquals(HeldViewSync.BASE_MIN, HeldViewSync.baseSpeed(Double.NaN), 1e-4);
        assertEquals(HeldViewSync.BASE_MAX, HeldViewSync.baseSpeed(9), 1e-4); // clamped
    }

    @Test
    void thePlayersOwnSpeedIsAddedToTheBase() {
        assertEquals(300, HeldViewSync.turnSpeed(300, 0), 1e-9);
        assertEquals(1200, HeldViewSync.turnSpeed(300, 900), 1e-9);
        assertEquals(300, HeldViewSync.turnSpeed(300, -900), 1e-9, "only movement in either direction is speed");
        assertEquals(300 + HeldViewSync.MANUAL_MAX, HeldViewSync.turnSpeed(300, 1e9), 1e-9);
    }

    @Test
    void manualSpeedComesFromTheMouseCountsOfTheFrame() {
        // 10 counts at 0.15° each in 50 ms: 1.5° / 0.05 s
        assertEquals(30, HeldViewSync.manualSpeed(10, 0, 0.15, 0.05), 1e-9);
        // both axes: a 3-4-5 turn at 0.1° per count in 10 ms
        assertEquals(50, HeldViewSync.manualSpeed(3, 4, 0.1, 0.01), 1e-9);
        assertEquals(0, HeldViewSync.manualSpeed(10, 0, 0.15, 0));
        assertEquals(HeldViewSync.MANUAL_MAX, HeldViewSync.manualSpeed(1e6, 1e6, 0.15, 0.001), 1e-9);
    }

    @Test
    void aCatchUpNeverTurnsPastTheView() {
        // the base and a fast hand would turn 132° in one frame if it were not clamped to the 2° gap
        assertEquals(2, HeldViewSync.step(2, HeldViewSync.turnSpeed(540, 2400), 0.05), 1e-9);
        assertEquals(0, HeldViewSync.step(0, 540, 0.05), 1e-9);
        assertEquals(0, HeldViewSync.step(2, 0, 0.05), 1e-9);
        assertEquals(0, HeldViewSync.step(2, 540, 0), 1e-9);
    }

    @Test
    void theFrameCapKeepsTheTurnInsideTheGap() {
        // 2940°/s over 50 ms is 147°: the 2° gap caps this frame at 40°/s, so the step is the gap and no more
        assertEquals(40, HeldViewSync.topSpeed(2, 540, 2400, 0.05), 1e-9);
        assertEquals(540, HeldViewSync.topSpeed(180, 540, 0, 0.05), 1e-9);
        assertEquals(2940, HeldViewSync.topSpeed(180, 540, 2400, 0), 1e-9);
        assertEquals(0, HeldViewSync.topSpeed(0, 540, 0, 0.05), 1e-9);
    }

    @Test
    void theBaseAloneClosesAHalfTurnInsideTheTimeLimit() {
        double left = 180, seconds = 0, dt = 1 / 60.0;
        while (left > 0.1) {
            left -= HeldViewSync.step(left, HeldViewSync.baseSpeed(0), dt);
            seconds += dt;
            assertTrue(seconds < 2, "the slowest base must close a half turn before the catch-up gives up");
            assertTrue(left >= 0, "a catch-up must never step past the view");
        }
        assertTrue(seconds < 0.75, "a half turn at the slowest base took " + seconds + " s");
    }

    @Test
    void thePlayersSpeedClosesTheGapFaster() {
        double dt = 1 / 60.0;
        int still = frames(60, 0, dt);
        int moving = frames(60, 1200, dt);
        assertTrue(moving < still, "moving the mouse must not slow the catch-up: still=" + still + " moving=" + moving);
        assertTrue(moving <= 4, "a fast hand closes 60° within four frames");
    }

    private static int frames(double gap, double manual, double dt) {
        int n = 0;
        while (gap > 0.1 && n < 10_000) {
            gap -= HeldViewSync.step(gap, HeldViewSync.turnSpeed(420, manual), dt);
            n++;
        }
        return n;
    }
}
