package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the synthetic noise calms at once while the player's mouse moves and comes back smoothly after it stops. */
class SteerBlendTest {
    private static final double PER_COUNT = 0.15;
    private static final double DT = 1 / 60.0;

    @Test
    void aStillMouseLeavesTheNoiseAlone() {
        assertEquals(0, SteerBlend.calm(0, 0, PER_COUNT, DT), 0);
    }

    @Test
    void movementCalmsAtOnceByHowManyCountsItIs() {
        assertEquals(0.5, SteerBlend.calm(0, PER_COUNT * 0.5, PER_COUNT, DT), 1e-12);
        assertEquals(1, SteerBlend.calm(0, PER_COUNT, PER_COUNT, DT), 1e-12);
        assertEquals(1, SteerBlend.calm(0, PER_COUNT * 5, PER_COUNT, DT), 1e-12);
    }

    @Test
    void calmFadesSmoothlyAfterThePlayerStops() {
        double calm = 1;
        for (double t = 0; t < 3 * SteerBlend.CALM_SECONDS; t += DT) {
            double next = SteerBlend.calm(calm, 0, PER_COUNT, DT);
            assertTrue(next < calm && next > calm * 0.8, next + " after " + calm);
            calm = next;
        }
        assertTrue(calm < 0.1, "still calm: " + calm);
        assertEquals(calm, SteerBlend.calm(calm, 0, PER_COUNT, 0), 0, "no time passed, nothing fades");
    }
}
