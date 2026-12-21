package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the drift, focus and effort-burst variation behind Aim Pull's human-like motion. */
class HumanAimTest {
    private static final double DT = 1.0 / 120;

    private static double[] sample(double speedSmooth, double pointSmooth, int steps, long seed) {
        HumanAim h = new HumanAim();
        Random rng = new Random(seed);
        double[] out = new double[steps * 3];
        for (int i = 0; i < steps; i++) {
            h.step(DT, speedSmooth, pointSmooth, rng);
            out[i * 3] = h.speed();
            out[i * 3 + 1] = h.pointX();
            out[i * 3 + 2] = h.pointY();
        }
        return out;
    }

    private static double mean(double[] a, int channel, int from, int to) {
        double s = 0;
        for (int i = from; i < to; i++) s += a[i * 3 + channel];
        return s / (to - from);
    }

    private static double rms(double[] a, int channel, int from, int to) {
        double s = 0;
        for (int i = from; i < to; i++) {
            double v = a[i * 3 + channel];
            s += v * v;
        }
        return Math.sqrt(s / (to - from));
    }

    private static double std(double[] a, int channel, int from, int to) {
        double m = mean(a, channel, from, to), s = 0;
        for (int i = from; i < to; i++) {
            double d = a[i * 3 + channel] - m;
            s += d * d;
        }
        return Math.sqrt(s / (to - from));
    }

    @Test
    void nothingMovesBeforeTimePasses() {
        HumanAim h = new HumanAim();
        h.step(0, 0.18, 0.45, new Random(1));
        assertEquals(0, h.speed(), 0);
        assertEquals(0, h.pointX(), 0);
        assertEquals(0, h.pointY(), 0);
    }

    @Test
    void speedAndPointVariationKeepZeroMeanAndUnitSpreadAtEverySmoothness() {
        double[][] settings = {{0.02, 0.05}, {0.18, 0.45}, {2.0, 3.0}}; // the sliders' fastest, defaults and slowest
        for (double[] s : settings) {
            // 2000 s: enough independent drift for the slowest settings, whose drift lasts several seconds
            double[] a = sample(s[0], s[1], 240000, 42);
            int warm = 2400; // 20 s: past the start-up and well into steady drift
            for (int channel = 0; channel < 3; channel++) {
                double avg = mean(a, channel, warm, 240000);
                double sd = std(a, channel, warm, 240000);
                String where = "smooth=" + s[0] + "/" + s[1] + " channel=" + channel;
                assertTrue(Math.abs(avg) < 0.12, where + " mean " + avg);
                assertTrue(sd > 0.8 && sd < 1.2, where + " std " + sd);
            }
        }
    }

    @Test
    void speedVariationHasBurstsRatherThanOnlySmoothDrift() {
        // an even Gaussian process with the same 180 ms smoothness changes almost only slowly; short bursts add fast
        // frame-to-frame steps on top of the slow drift, so the step size is a real share of the total spread
        double[] a = sample(0.18, 0.45, 12000, 7);
        double diff = 0;
        for (int i = 1201; i < 12000; i++) diff += Math.pow(a[i * 3] - a[(i - 1) * 3], 2);
        double step = Math.sqrt(diff / (12000 - 1201));
        assertTrue(step > 0.12, "speed step " + step);
    }

    @Test
    void pointDriftStaysSmallAndMakesQuickCorrections() {
        double[] a = sample(0.18, 0.45, 24000, 9);
        double max = 0, maxStep = 0;
        for (int i = 1200; i < 24000; i++) {
            max = Math.max(max, Math.abs(a[i * 3 + 1]));
            maxStep = Math.max(maxStep, Math.abs(a[i * 3 + 1] - a[(i - 1) * 3 + 1]));
        }
        assertTrue(max < 5, "point stayed bounded: " + max);
        assertTrue(maxStep > 0.05, "point made a quick correction: " + maxStep);
    }

    @Test
    void theSameSettingsGiveCloseToTheSameSpreadAtSixtyAndOneHundredTwentyFrames() {
        double[] slow = sample(0.18, 0.45, 14400, 3); // 120 s at 120 fps
        HumanAim h = new HumanAim();
        Random rng = new Random(4);
        double speed = 0, point = 0;
        int n = 7200, warm = 600; // 120 s at 60 fps
        for (int i = 0; i < n; i++) {
            h.step(2 * DT, 0.18, 0.45, rng);
            if (i >= warm) {
                speed += h.speed() * h.speed();
                point += h.pointX() * h.pointX();
            }
        }
        speed = Math.sqrt(speed / (n - warm));
        point = Math.sqrt(point / (n - warm));
        double slowSpeed = rms(slow, 0, warm, 14400), slowPoint = rms(slow, 1, warm, 14400);
        assertTrue(Math.abs(speed - slowSpeed) < 0.18 * slowSpeed, "speed " + speed + " vs " + slowSpeed);
        assertTrue(Math.abs(point - slowPoint) < 0.18 * slowPoint, "point " + point + " vs " + slowPoint);
    }
}
