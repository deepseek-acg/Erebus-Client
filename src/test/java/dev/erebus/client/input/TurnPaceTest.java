package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TurnPaceTest {
    private static final double EASE = 60, MIN = 300, MAX = 2400, TOL = 3;

    /** The same law MouseSim moves by, frame by frame: seconds until {@code tol} is left. */
    private static double played(double angle, double tol, double ease, double min, double max) {
        double gap = angle, dt = 1.0E-4, time = 0;
        while (gap > tol && time < 10) {
            gap -= Math.min(gap, Math.min(Math.max(gap * (1 - Math.exp(-ease * dt)), min * dt), max * dt));
            time += dt;
        }
        return time;
    }

    @Test
    void secondsIsTheTimeTheTurnReallyTakes() {
        for (double[] c : new double[][]{{90, 30, 300, 2400}, {90, 60, 300, 700}, {20, 12, 40, 400}, {8, 30, 300, 2400},
                {180, 12, 40, 900}}) {
            assertEquals(played(c[0], TOL, c[1], c[2], c[3]), TurnPace.seconds(c[0], TOL, c[1], c[2], c[3]), 0.002);
        }
        assertEquals(0, TurnPace.seconds(2, TOL, EASE, MIN, MAX));
    }

    @Test
    void theSlowestTurnThatArrivesInTimeIsTaken() {
        double pace = TurnPace.topSpeed(90, TOL, 0.125, EASE, MIN, MAX);
        assertTrue(pace < 900, "a quarter turn in two and a half ticks needs no flick, was " + pace);
        assertTrue(TurnPace.seconds(90, TOL, EASE, MIN, pace) <= 0.1251);
        assertTrue(TurnPace.seconds(90, TOL, EASE, MIN, pace * 0.97) > 0.125, "a slower one would be late");
    }

    @Test
    void moreTimeMeansASlowerTurnDownToTheSlowEnd() {
        double last = Double.MAX_VALUE;
        for (int ticks = 1; ticks <= 10; ticks++) {
            double pace = TurnPace.topSpeed(90, TOL, (ticks - 0.5) * 0.05, EASE, MIN, MAX);
            assertTrue(pace <= last && pace >= MIN && pace <= MAX);
            last = pace;
        }
        assertEquals(MIN, last);
    }

    @Test
    void withNoTimeItGoesAsFastAsItMay() {
        assertEquals(MAX, TurnPace.topSpeed(170, TOL, 0.025, EASE, MIN, MAX));
        assertEquals(MAX, TurnPace.topSpeed(90, TOL, 0, EASE, MIN, MAX));
        assertEquals(500, TurnPace.topSpeed(90, TOL, 1, EASE, 500, 500));
    }

    @Test
    void aWiderTurnIsFasterAndASmallerOneSlower() {
        assertEquals(610, TurnPace.sized(45, 320, 610), 1e-6);
        assertTrue(TurnPace.sized(90, 320, 610) > 900, "a quarter turn " + TurnPace.sized(90, 320, 610));
        assertTrue(TurnPace.sized(25, 320, 610) < 450, "a small turn " + TurnPace.sized(25, 320, 610));
    }

    @Test
    void turnsOfAnySizeTakeMoreAlikeTimes() {
        double small = 30, wide = 120;
        double before = TurnPace.seconds(wide, TOL, 30, 320, 610) / TurnPace.seconds(small, TOL, 30, 320, 610);
        double now = TurnPace.seconds(wide, TOL, 30, 320, TurnPace.sized(wide, 320, 610))
                / TurnPace.seconds(small, TOL, 30, 320, TurnPace.sized(small, 320, 610));
        assertTrue(now < 0.75 * before, "four times as far took " + before + " times as long, now " + now);
        assertTrue(now > 1.2, "but still longer, as with a hand: " + now);
    }

    @Test
    void theSizedSpeedStaysWithinASaneRange() {
        assertEquals(320, TurnPace.sized(2, 320, 610), 1e-6);                   // never below the low end
        assertEquals(TurnPace.FASTEST, TurnPace.sized(180, 320, 900), 1e-6);    // no faster than a quick hand
        assertEquals(1800, TurnPace.sized(180, 200, 1800), 1e-6);               // unless it was set faster than that
        assertEquals(100, TurnPace.sized(10, 320, 100), 1e-6);                  // ends the wrong way round
    }
}
