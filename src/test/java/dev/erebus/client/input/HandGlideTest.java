package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The hand between two turns: it keeps moving, stays where the click still works, and never jumps. */
class HandGlideTest {
    private static final double[] RATES = {30, 60, 144, 240};

    private static HandGlide.Room room(double half) {
        return HandGlide.Room.around(0, 0, half);
    }

    @Test
    void itStaysInItsRoomWhateverSpeedItComesInWith() {
        for (double fps : RATES) {
            for (int seed = 0; seed < 30; seed++) {
                Random rng = new Random(seed);
                HandGlide hand = new HandGlide();
                for (int i = 0; i < 10; i++) hand.chase(900, -500, 1 / fps); // a turn arriving fast
                double yaw = -4, pitch = 2;
                for (int i = 0; i < fps * 5; i++) {
                    double[] d = hand.glide(room(5), yaw, pitch, 0, 1 / fps, rng);
                    yaw += d[0];
                    pitch += d[1];
                    assertTrue(Math.abs(yaw) <= 5.0001 && Math.abs(pitch) <= 5.0001, fps + " fps: " + yaw + ", " + pitch);
                }
            }
        }
    }

    @Test
    void itIsRarelyStillAndTurnsAroundLikeAPersonDoes() {
        double still = 0, frames = 0, same = 0, back = 0, n = 0;
        for (int seed = 0; seed < 20; seed++) {
            Random rng = new Random(seed);
            HandGlide hand = new HandGlide();
            double yaw = 0, pitch = 0, dt = 1 / 200.0;
            double[][] v = new double[2000][];
            for (int i = 0; i < v.length; i++) {
                double[] d = hand.glide(room(6), yaw, pitch, 0, dt, rng);
                yaw += d[0];
                pitch += d[1];
                v[i] = new double[]{d[0] / dt, d[1] / dt};
                frames++;
                if (Math.hypot(v[i][0], v[i][1]) < 5) still++;
            }
            for (int i = 200; i + 30 < v.length; i += 10) {
                same += cos(v[i], v[i + 10]);
                back += cos(v[i], v[i + 30]);
                n++;
            }
        }
        assertTrue(still / frames < 0.2, "still for " + still / frames);
        assertTrue(same / n > 0.3, "50 ms on it goes the same way: " + same / n);
        assertTrue(back / n < 0, "150 ms on it has mostly turned around: " + back / n);
    }

    private static double cos(double[] a, double[] b) {
        double l = Math.hypot(a[0], a[1]) * Math.hypot(b[0], b[1]);
        return l < 1e-9 ? 0 : (a[0] * b[0] + a[1] * b[1]) / l;
    }

    @Test
    void aRoomThatMovedAwayBringsItBackInsteadOfSnapping() {
        HandGlide hand = new HandGlide();
        Random rng = new Random(3);
        double yaw = -4, dt = 1 / 200.0, last = 0;
        HandGlide.Room moved = new HandGlide.Room(0, 10, -5, 5, 0, 0);
        for (int i = 0; i < 60; i++) {
            double[] d = hand.glide(moved, yaw, 0, 0, dt, rng);
            assertTrue(Math.abs(d[0]) < 1, "one frame never jumps: " + d[0]);
            yaw += d[0];
            last = d[0];
        }
        assertTrue(yaw > -0.5, "back at the edge or inside: " + yaw + " " + last);
    }

    @Test
    void itGoesAlongWithARoomThatMoves() {
        HandGlide hand = new HandGlide();
        Random rng = new Random(5);
        double yaw = 0, mid = 0, dt = 1 / 200.0;
        for (int i = 0; i < 100; i++) {
            mid += 60 * dt;
            yaw += hand.glide(new HandGlide.Room(mid - 4, mid + 4, -4, 4, 60, 0), yaw, 0, 1, dt, rng)[0];
        }
        assertTrue(yaw > 15 && yaw < 34, "followed 30 degrees by " + yaw);
    }

    @Test
    void thePlayersOwnMouseIsLeftAlone() {
        HandGlide hand = new HandGlide();
        Random rng = new Random(1);
        double moved = 0;
        for (int i = 0; i < 200; i++) moved += Math.abs(hand.glide(room(6), 3, 0, 1, 0.005, rng)[0]);
        assertEquals(0, moved, 1e-9);
    }

    @Test
    void aFlickOutOfTheRoomIsNotPulledBack() {
        HandGlide hand = new HandGlide();
        Random rng = new Random(1);
        for (int i = 0; i < 100; i++) assertEquals(0, hand.glide(room(3), 12, -8, 1, 0.005, rng)[0], 1e-9);
    }

    @Test
    void aTurnBendsFromTheSpeedItHasAndARoomTooSmallStaysAlmostStill() {
        HandGlide hand = new HandGlide();
        for (int i = 0; i < 50; i++) hand.chase(400, 0, 0.005);
        double[] first = hand.chase(0, 400, 0.005);
        assertTrue(first[0] > 0.5 && first[1] > 0, "still going the old way, already bending: " + first[0]);
        for (int i = 0; i < 20; i++) first = hand.chase(0, 400, 0.005);
        assertTrue(first[0] < 0.05 && first[1] > 1.8, "and then going the new way");

        HandGlide tight = new HandGlide();
        Random rng = new Random(2);
        double yaw = 0;
        for (int i = 0; i < 1000; i++) {
            yaw += tight.glide(room(0.1), yaw, 0, 0, 0.005, rng)[0];
            assertTrue(Math.abs(yaw) <= 0.1001);
        }
    }

    @Test
    void lettingGoRunsOut() {
        HandGlide hand = new HandGlide();
        for (int i = 0; i < 50; i++) hand.chase(300, 0, 0.005);
        double went = 0;
        for (int i = 0; i < 100; i++) went += hand.coast(0.005)[0];
        assertTrue(went > 5 && went < 25, "ran on for " + went);
        assertTrue(hand.speed() < HandGlide.STILL);
    }
}
