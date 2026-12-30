package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When a held camera goes back to the player. */
class CameraGuardTest {
    private static final long FRAME = 10_000_000L;
    private long now = 5_000_000_000L;

    /** Seconds until the guard steps in, or -1 if it doesn't within {@code seconds}. */
    private double run(CameraGuard g, double seconds, boolean held, double hand) {
        g.frame(now, false, 0);
        for (int i = 1; i <= seconds * 100; i++) {
            now += FRAME;
            if (g.frame(now, held, hand)) return i / 100.0;
        }
        return -1;
    }

    @Test
    void aHandFightingAHeldCameraGetsItBack() {
        CameraGuard g = new CameraGuard();
        assertEquals(2, run(g, 10, true, 0.5), 0.02);
        assertTrue(g.restingAt(now));
        assertFalse(g.restingAt(now + CameraGuard.REST_NANOS));
        assertFalse(g.restingAt(now + CameraGuard.REST_NANOS + FRAME));
    }

    @Test
    void aStillHandOrAFreeCameraIsLeftAlone() {
        assertEquals(-1, run(new CameraGuard(), 10, true, 0));
        assertEquals(-1, run(new CameraGuard(), 10, false, 5));
        assertEquals(-1, run(new CameraGuard(), 4, true, 0.01)); // a hand trembling on the mouse
        assertFalse(new CameraGuard().restingAt(now));
    }

    @Test
    void everyTurnStartsItsOwnCount() {
        CameraGuard g = new CameraGuard();
        for (int i = 0; i < 5; i++) assertEquals(-1, run(g, 1.5, true, 1));
    }
}
