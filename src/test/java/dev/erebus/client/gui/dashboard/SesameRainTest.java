package dev.erebus.client.gui.dashboard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The "open sesame" rain: seeds come from above the screen, only fall, spread out, and all leave. */
class SesameRainTest {
    @Test
    void everySeedFallsFromAboveTheScreenToBelowIt() {
        for (int i = 0; i < SesameRain.SEEDS; i++) {
            float first = Float.NaN, last = Float.NaN;
            for (float t = 0f; t < SesameRain.LASTS + 0.5f; t += 0.002f) {
                SesameRain.Seed s = SesameRain.at(i, t);
                if (s == null) continue;
                if (Float.isNaN(first)) first = s.y();
                else assertTrue(s.y() >= last, "seed " + i + " went up");
                last = s.y();
            }
            assertTrue(first < 0f, "seed " + i + " starts at " + first);
            assertTrue(last > 1f, "seed " + i + " ends at " + last);
        }
    }

    @Test
    void theRainCoversTheWidthAndEnds() {
        int[] tenths = new int[10];
        for (int i = 0; i < SesameRain.SEEDS; i++) {
            assertNull(SesameRain.at(i, SesameRain.LASTS + 0.01f));
            float start = 3f * i / SesameRain.SEEDS;
            SesameRain.Seed s = SesameRain.at(i, start + 0.001f);
            assertNotNull(s);
            tenths[Math.min(9, Math.max(0, (int) (s.x() * 10)))]++;
        }
        for (int n : tenths) assertTrue(n >= 4, "a tenth of the width got " + n + " seeds");
        assertEquals(SesameRain.SEEDS, java.util.Arrays.stream(tenths).sum());
    }
}
