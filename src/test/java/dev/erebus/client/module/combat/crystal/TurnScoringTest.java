package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the turn-time model and the spot score. */
class TurnScoringTest {
    @Test
    void turnTicks() {
        assertEquals(0, TurnModel.ticks(3, 4, 1800, 200, 30));
        int t30 = TurnModel.ticks(30, 4, 1800, 200, 30);
        assertTrue(t30 >= 2 && t30 <= 3, "30° took " + t30);
        int last = 0;
        for (int a = 5; a <= 180; a += 5) {
            int t = TurnModel.ticks(a, 4, 1800, 200, 30);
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

    @Test
    void aSmallBlastIsLeftForLess() {
        assertEquals(5, Scoring.switchGain(5, 30), 1e-9);
        assertEquals(3, Scoring.switchGain(5, 10), 1e-9);
        assertEquals(1, Scoring.switchGain(5, 1), 1e-9);
        assertEquals(0.5, Scoring.switchGain(0.5, 30), 1e-9);
    }

    @Test
    void aLateBlastCostsItsShare() {
        assertEquals(0, Scoring.lateCost(20, 30, 0, false), 1e-9);
        assertEquals(0, Scoring.lateCost(20, 30, -4, false), 1e-9);
        assertEquals(4, Scoring.lateCost(20, 30, 4, false), 1e-9);
        assertEquals(10, Scoring.lateCost(20, 30, 50, false), 1e-9);
        // overkill isn't lost, and a knock-up has its own price
        assertEquals(6, Scoring.lateCost(50, 10, 10, false), 1e-9);
        assertEquals(0, Scoring.lateCost(20, 30, 4, true), 1e-9);
    }

    @Test
    void aNewBlockCloseByBeatsAFarTurn() {
        // the same 20 damage: a base 70 degrees away, three ticks later than a block to be placed right in front
        double far = Scoring.score(20, 30, false, false, 0, 6, false, Kind.BASE, 70)
                - Scoring.lateCost(20, 30, 5, false);
        double close = Scoring.score(20, 30, false, false, 0, 4, false, Kind.OBSIDIAN, 10)
                - Scoring.lateCost(20, 30, 2, false) - SpotSearch.OBSIDIAN_MARGIN;
        assertTrue(close > far, close + " vs " + far);
    }
}
