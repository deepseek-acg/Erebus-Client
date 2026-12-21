package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the sideways bow of a turn, where it peaks, and the promise that it never slows a turn. */
class TurnShapeTest {

    @Test
    void theBowIsZeroAtBothEndsAndStrongestAtThePeak() {
        double curve = 0.2, peak = 0.32;
        assertEquals(0, TurnShape.bend(0, curve, 1, peak), 1e-12);
        assertEquals(0, TurnShape.bend(1, curve, 1, peak), 1e-12);
        assertEquals(curve, TurnShape.bend(peak, curve, 1, peak), 1e-12);
        assertTrue(TurnShape.bend(peak - 0.1, curve, 1, peak) < curve);
        assertTrue(TurnShape.bend(peak + 0.1, curve, 1, peak) < curve);
    }

    @Test
    void aLaterPeakMovesTheStrongestPartOfTheBow() {
        double early = TurnShape.bend(0.3, 0.2, 1, 0.28);
        double later = TurnShape.bend(0.3, 0.2, 1, 0.36);
        assertTrue(early > later);
        assertTrue(TurnShape.bend(0.34, 0.2, 1, 0.36) > TurnShape.bend(0.34, 0.2, 1, 0.28));
    }

    @Test
    void theBendKeepsItsSideAndNeverExceedsTheProfileCurve() {
        for (double progress = 0; progress <= 1; progress += 0.01) {
            double positive = TurnShape.bend(progress, 0.3, 1, 0.3);
            double negative = TurnShape.bend(progress, 0.3, -1, 0.3);
            assertTrue(positive >= 0 && positive <= 0.3 + 1e-12);
            assertEquals(-positive, negative, 1e-12);
        }
        assertEquals(0.0, TurnShape.bend(0.5, 0, 1, 0.3), 0.0);
        assertEquals(TurnShape.bend(0.5, 0.3, 1, TurnShape.MAX_CURVE_PEAK), TurnShape.bend(0.5, 0.3, 1, 5), 1e-12);
    }

    @Test
    void aRecordedBendIsAppliedThroughTheStyleAndBowsThePath() {
        CameraProfile style = new CameraProfile(5, 5, 0, 800, 1200, 60, 0.1f, 2, 2, 20, 40, 0.3f, 0.5f,
                0.18f, 0.3f, 0.4f, 300, 500, 0.1f, 0.15f, java.util.List.of());
        CameraStyle.load(style.toJson());
        MouseSim.Profile shaped = CameraStyle.shaped(new MouseSim.Profile(900, 25, 14, 0.15f, 0f, 1.5f, 10f), true);
        assertEquals(0.18f, shaped.curve(), 1e-6f);
        assertEquals(0.3f, shaped.curvePeak(), 1e-6f);
        // the generated path bows by a few percent of the turn, widest a little after its bend peak
        double[] bow = bowOf(60, shaped.curve(), shaped.curvePeak());
        assertTrue(bow[0] > 0.02 && bow[0] < 0.05, "widest " + bow[0]);
        assertTrue(bow[1] > 0.42 && bow[1] < 0.58, "widest at " + bow[1]);
        CameraStyle.forget();
    }

    /** {widest sideways offset as a share of the turn, where it falls as a share of the turn} for a 60-degree turn. */
    private static double[] bowOf(double angle, double curve, double peak) {
        double x = 0, y = 0;
        double dist = angle;
        double maxSide = 0, maxAt = 0;
        for (int i = 0; i < 480 && dist > 0.075; i++) {
            double move = Math.min(Math.max(dist * (1 - Math.exp(-14 / 60.0)), 25 / 60.0), Math.min(900 / 60.0, dist));
            double progress = 1 - Math.min(1, dist / angle);
            double bend = TurnShape.bend(progress, curve, 1, peak);
            double dx = x - angle, dy = y; // remaining vector from (x, y) to target (angle, 0)
            double len = Math.hypot(dx, dy);
            double ux = -dx / len, uy = -dy / len;
            double vx = ux - uy * bend, vy = uy + ux * bend;
            double vl = Math.hypot(vx, vy);
            x += vx / vl * move;
            y += vy / vl * move;
            dist = Math.hypot(angle - x, y);
            if (Math.abs(y) > maxSide) {
                maxSide = Math.abs(y);
                maxAt = x / angle;
            }
        }
        return new double[]{maxSide / angle, maxAt};
    }

    @Test
    void aBumpShapedTurnArrivesNoLaterThanTheOldBow() {
        double[] angles = {2, 5, 15, 30, 60, 90, 120, 180, 270};
        double[] eases = {8, 12, 14, 18, 22, 30, 40, 80};
        double[] curves = {0.05, 0.15, 0.25, 0.4, 0.5};
        double[][] speeds = {{900, 25}, {400, 25}, {900, 80}, {6000, 600}, {200, 80}};
        double[] rates = {15, 20, 24, 30, 60, 90, 144, 240};
        for (double peak : new double[]{TurnShape.MIN_CURVE_PEAK, 0.3, TurnShape.MAX_CURVE_PEAK}) {
            for (double fps : rates) {
                for (double angle : angles) {
                    for (double ease : eases) {
                        for (double curve : curves) {
                            for (double[] speed : speeds) {
                                int old = frames(angle, ease, curve, speed[0], speed[1], 1 / fps, peak, false);
                                int now = frames(angle, ease, curve, speed[0], speed[1], 1 / fps, peak, true);
                                String where = "angle=" + angle + " ease=" + ease + " curve=" + curve
                                        + " max=" + speed[0] + " min=" + speed[1] + " fps=" + fps + " peak=" + peak;
                                assertTrue(now <= old, where + ": " + now + " > " + old);
                            }
                        }
                    }
                }
            }
        }
    }

    /** Frames until the same step rule lands within half a default mouse count, old bend or bump bend. */
    private static int frames(double angle, double ease, double curve, double max, double min, double dt, double peak,
                              boolean bump) {
        double dist = angle;
        int n = 0;
        while (dist > 0.075 && n < 2000) {
            double move = Math.max(dist * (1 - Math.exp(-ease * dt)), min * dt);
            move = Math.min(Math.min(move, max * dt), dist);
            double progress = 1 - Math.min(1, dist / angle);
            double bend = bump ? TurnShape.bend(progress, curve, 1, peak) : curve * Math.min(1, dist / angle);
            double along = move / Math.sqrt(1 + bend * bend), side = move * bend / Math.sqrt(1 + bend * bend);
            dist = Math.hypot(dist - along, side);
            n++;
        }
        return n;
    }
}
