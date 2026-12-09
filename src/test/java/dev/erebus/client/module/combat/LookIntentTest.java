package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: who the player has been looking at, and when that is reason enough to change targets. */
class LookIntentTest {
    @Test
    void aFirstSightingIsItsOwnAverage() {
        LookIntent look = new LookIntent();
        look.see(1, 30, 0);
        assertEquals(30, look.recent(1, 99), 1e-9);
        assertEquals(12, look.recent(2, 12), 1e-9); // never seen: the angle now stands in
    }

    @Test
    void theAverageFollowsTheAngleGradually() {
        LookIntent look = new LookIntent();
        look.see(1, 40, 0);
        look.see(1, 0, 1);
        assertEquals(34, look.recent(1, 0), 1e-9); // 40 + 0.15 * (0 - 40)
        for (int t = 2; t < 40; t++) look.see(1, 0, t);
        assertTrue(look.recent(1, 0) < 1);
    }

    @Test
    void aSecondLookOnTheSameTickDoesNotCountTwice() {
        LookIntent look = new LookIntent();
        look.see(1, 40, 0);
        look.see(1, 0, 1);
        look.see(1, 0, 1);
        assertEquals(34, look.recent(1, 0), 1e-9);
    }

    @Test
    void someoneNotSeenForAWhileIsForgotten() {
        LookIntent look = new LookIntent();
        look.see(1, 40, 0);
        look.see(2, 10, 30);
        look.forget(50);
        assertEquals(1, look.size());
        assertEquals(5, look.recent(1, 5), 1e-9);
        look.see(2, 50, 100); // a sighting after a long gap starts over rather than averaging with the old one
        assertEquals(50, look.recent(2, 0), 1e-9);
    }

    @Test
    void theOneTrackedForAWhileBeatsOneTheViewSwungPast() {
        // the tracked one is 12 degrees off right now, the other 6, but the other was 60 off until this tick
        LookIntent look = new LookIntent();
        for (int t = 0; t < 20; t++) {
            look.see(1, 4, t);
            look.see(2, 60, t);
        }
        look.see(1, 12, 20);
        look.see(2, 6, 20);
        double tracked = LookIntent.score(12, look.recent(1, 12), 5, false);
        double swungPast = LookIntent.score(6, look.recent(2, 6), 5, false);
        assertTrue(tracked < swungPast);
    }

    @Test
    void aSmashThatCanLandOutweighsAFewDegrees() {
        assertTrue(LookIntent.score(15, 15, 4, true) < LookIntent.score(8, 8, 4, false));
    }

    @Test
    void switchingTakesAClearMargin() {
        assertFalse(LookIntent.worthSwitching(10, 15));
        assertTrue(LookIntent.worthSwitching(5, 15));
    }

    @Test
    void aBadAngleIsIgnored() {
        LookIntent look = new LookIntent();
        look.see(1, Double.NaN, 0);
        assertEquals(0, look.size());
    }
}
