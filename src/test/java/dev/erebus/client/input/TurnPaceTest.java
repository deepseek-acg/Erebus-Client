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
}
