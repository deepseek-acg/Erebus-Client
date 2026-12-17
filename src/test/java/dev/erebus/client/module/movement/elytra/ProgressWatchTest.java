package dev.erebus.client.module.movement.elytra;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the rule that stops a flight which has stopped getting anywhere. */
class ProgressWatchTest {
    @Test
    void stopsOnlyAfterThePatienceWithoutGain() {
        ProgressWatch watch = new ProgressWatch(1.5, 400);
        for (int i = 0; i < 400; i++) {
            watch.tick();
            assertFalse(watch.stuck(500), "tick " + i);
        }
        watch.tick();
        assertTrue(watch.stuck(500), "400 ticks at the same distance is stuck");
    }

    @Test
    void gettingCloserRefreshesTheTimer() {
        ProgressWatch watch = new ProgressWatch(1.5, 100);
        for (int i = 0; i < 90; i++) {
            watch.tick();
            watch.stuck(500);
        }
        watch.tick();
        assertFalse(watch.stuck(498), "two blocks closer is progress");
        for (int i = 0; i < 99; i++) {
            watch.tick();
            assertFalse(watch.stuck(498), "the gain bought another 100 ticks: " + i);
        }
        watch.tick();
        assertTrue(watch.stuck(498));
    }

    @Test
    void aResetStartsThePatienceOver() {
        ProgressWatch watch = new ProgressWatch(1, 50);
        for (int i = 0; i < 200; i++) {
            watch.tick();
            watch.stuck(100);
        }
        assertTrue(watch.stuck(100));
        watch.reset();
        assertFalse(watch.stuck(500), "a new route can start much further away");
        for (int i = 0; i < 49; i++) {
            watch.tick();
            assertFalse(watch.stuck(500));
        }
        watch.tick();
        assertTrue(watch.stuck(500));
    }

    @Test
    void smallDriftIsNotProgress() {
        ProgressWatch watch = new ProgressWatch(1.5, 10);
        for (int i = 0; i < 10; i++) {
            watch.tick();
            assertFalse(watch.stuck(100 - i * 0.1), "0.1 a tick is 1 block in total, under the gain");
        }
        watch.tick();
        assertTrue(watch.stuck(99));
    }

    @Test
    void tickingOnItsOwnNeverCountsAsStuck() {
        // the module ticks it even on the ground and in screens, but only asks when the flight is on the route
        ProgressWatch watch = new ProgressWatch(1, 5);
        for (int i = 0; i < 100; i++) watch.tick();
        assertFalse(watch.stuck(500), "the first measurement is not a stall");
    }
}
