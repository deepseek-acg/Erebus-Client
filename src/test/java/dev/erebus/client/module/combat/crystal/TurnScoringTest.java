package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the turn-time model and the spot score. */
class TurnScoringTest {
    @Test
    void turnTicks() {
        assertEquals(0, TurnModel.ticks(3, 4, 1800, 200, 30, 1));
        int t30 = TurnModel.ticks(30, 4, 1800, 200, 30, 1);
        assertTrue(t30 >= 2 && t30 <= 3, "30° took " + t30);
        int half = TurnModel.ticks(30, 4, 1800, 200, 30, 0.5);
        assertTrue(Math.abs(half - 2 * t30) <= 1, "pull 0.5 took " + half);
        assertEquals(half, TurnModel.ticks(30, 4, 1800, 200, 30, 50)); // a percentage
        int last = 0;
        for (int a = 5; a <= 180; a += 5) {
            int t = TurnModel.ticks(a, 4, 1800, 200, 30, 1);
            assertTrue(t >= last);
            last = t;
        }
    }

    @Test
    void killBeatsBiggerValue() {
        double kill = Scoring.score(10, 9, true, false, 0, 2, false, Kind.BASE, 0);
        double big = Scoring.score(25, 40, false, false, 0, 2, false, Kind.BASE, 0);
        assertTrue(kill > big);
    }

    @Test
    void timeCostsInALift() {
        double a = Scoring.score(20, 30, false, false, 0, 2, true, Kind.BASE, 0);
        double b = Scoring.score(20, 30, false, false, 0, 5, true, Kind.BASE, 0);
        assertEquals(3, a - b, 1e-9);
        // on the ground the same 3 ticks cost 0.6
        double ga = Scoring.score(20, 30, false, false, 0, 2, false, Kind.BASE, 0);
        double gb = Scoring.score(20, 30, false, false, 0, 5, false, Kind.BASE, 0);
        assertEquals(0.6, ga - gb, 1e-9);
    }

    @Test
    void kindAdjustments() {
        double base = Scoring.score(20, 30, false, false, 0, 2, false, Kind.BASE, 0);
        assertEquals(-1.5, Scoring.score(20, 30, false, false, 0, 2, false, Kind.OBSIDIAN, 0) - base, 1e-9);
        assertEquals(1, Scoring.score(20, 30, false, false, 0, 2, false, Kind.STANDING, 0) - base, 1e-9);
        assertEquals(-0.5, Scoring.score(20, 30, false, false, 1, 2, false, Kind.BASE, 0) - base, 1e-9);
        assertEquals(-0.3, Scoring.score(20, 30, false, false, 0, 2, false, Kind.BASE, 30) - base, 1e-9);
    }

    @Test
    void overkillIsWorthNothing() {
        assertEquals(Scoring.score(50, 10, false, true, 0, 0, false, Kind.BASE, 0),
                Scoring.score(90, 10, false, true, 0, 0, false, Kind.BASE, 0), 1e-9);
    }
}
