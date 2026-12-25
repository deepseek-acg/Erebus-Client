package dev.erebus.client.render.brand;

import dev.erebus.client.render.brand.LogoGeometry.Poly;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The cape's logo comes out whole: solid strokes, soft cut edges, and the E's open side left open. */
class LogoBitmapTest {
    @Test
    void squareCoversWholePixelsAndHalvesAtItsEdge() {
        Poly square = new Poly(new float[]{1f, 3f, 3f, 1f}, new float[]{1f, 1f, 3f, 3f});
        float[] c = LogoBitmap.coverage(new Poly[]{square}, 4, 4, 0.5f, 0f, 1f, 4);
        assertEquals(1f, c[1 * 4 + 2], 1e-6f, "inside");
        assertEquals(0.5f, c[1 * 4 + 1], 1e-6f, "half over the left edge");
        assertEquals(0f, c[0], 1e-6f, "outside");
    }

    @Test
    void overlappingStrokesStaySolid() {
        // the arms lie over the spine: wound the same way twice must not cut a hole
        Poly a = new Poly(new float[]{0f, 2f, 2f, 0f}, new float[]{0f, 0f, 2f, 2f});
        float[] c = LogoBitmap.coverage(new Poly[]{a, a}, 2, 2, 0f, 0f, 1f, 2);
        for (float v : c) assertEquals(1f, v, 1e-6f);
    }

    @Test
    void markIsSolidInTheSpineAndOpenBetweenTheArms() {
        Poly[] body = LogoBitmap.markBody();
        assertTrue(LogoBitmap.inside(body, 25f, 50f), "spine");
        assertTrue(!LogoBitmap.inside(body, 60f, 35f), "gap between the top and middle arms");
        assertTrue(LogoBitmap.inside(LogoBitmap.ember(), LogoGeometry.EMBER_X, LogoGeometry.EMBER_Y), "ember");
        assertTrue(!LogoBitmap.inside(body, LogoGeometry.EMBER_X, LogoGeometry.EMBER_Y), "ember floats free");
    }

    @Test
    void wordmarkLaysOutAsWideAsItsLetters() {
        float[] b = LogoBitmap.bounds(LogoBitmap.wordmark());
        assertEquals(0f, b[1], 1e-4f);
        assertEquals(LogoGeometry.CAP, b[3], 1e-4f);
        // the slant pushes the last letter's top a little past its advance
        assertTrue(b[2] >= LogoGeometry.WORDMARK_WIDTH && b[2] < LogoGeometry.WORDMARK_WIDTH + 2f, "width " + b[2]);
    }
}
