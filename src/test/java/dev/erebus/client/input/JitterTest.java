package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JitterTest {
    /** The tick a delay lands in over many draws: the average stays the delay that was set. */
    @Test
    void averageStaysWhereItWasSet() {
        Random r = new Random(7);
        for (int n : new int[]{2, 3, 6, 12}) {
            double sum = 0;
            int changed = 0, draws = 200_000;
            for (int i = 0; i < draws; i++) {
                int t = Jitter.ticks(n, Jitter.clip(r.nextGaussian(), 10), r.nextDouble());
                sum += t;
                if (t != n) changed++;
                assertTrue(Math.abs(t - n) <= 1, "10 ms of noise moves a delay by one tick at most, got " + t + " for " + n);
            }
            assertEquals(n, sum / draws, 0.01, "mean of a " + n + "-tick delay");
            // E|noise| / 50 ms = 10 * sqrt(2/pi) / 50 ~ 0.16: slight, but there
            double share = (double) changed / draws;
            assertTrue(share > 0.12 && share < 0.20, "share of delays moved a tick: " + share);
        }
    }

    @Test
    void zeroStaysTheSameTickAndOneNeverDropsToIt() {
        Random r = new Random(3);
        for (int i = 0; i < 50_000; i++) {
            double noise = Jitter.clip(r.nextGaussian(), 20);
            assertEquals(0, Jitter.ticks(0, noise, r.nextDouble()));
            assertTrue(Jitter.ticks(1, noise, r.nextDouble()) >= 1);
        }
    }

    @Test
    void wholeTicksAreUntouchedWithoutNoise() {
        for (int n = 1; n < 30; n++) assertEquals(n, Jitter.ticks(n, 0, 0.999));
    }

    @Test
    void noiseIsCutOff() {
        assertEquals(2.5 * 10, Jitter.clip(9, 10), 1e-9);
        assertEquals(-2.5 * 10, Jitter.clip(-9, 10), 1e-9);
        assertEquals(5, Jitter.clip(0.5, 10), 1e-9);
        // the widest spread the setting allows still moves a delay by one tick at most
        Random r = new Random(11);
        for (int i = 0; i < 50_000; i++) {
            int t = Jitter.ticks(5, Jitter.clip(r.nextGaussian(), 20), r.nextDouble());
            assertTrue(t >= 4 && t <= 6, "got " + t);
        }
    }

    @Test
    void screenInputIsHeldBackAndNeverPastTheNextTick() {
        assertEquals(0, Jitter.screenDelayMs(0, 10), 1e-9);
        assertEquals(10, Jitter.screenDelayMs(-1, 10), 1e-9); // later, never earlier
        assertEquals(Jitter.SCREEN_MAX_MS, Jitter.screenDelayMs(3, 20), 1e-9);
        assertTrue(Jitter.SCREEN_MAX_MS < Jitter.TICK_MS);
    }
}
