package dev.erebus.client.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the rounded shapes drawn under a rotated or tiny pose: the GUI pipeline culls back faces, so every quad has
 * to be wound like the game's own rectangles, and the soft edge has to sit evenly around the shape.
 */
class QuadBatchTest {
    private static final int COLOR = 0xFFFF7A3C;
    /** Screen pixels per GUI unit: a tiny pose, GUI scales 1 to 4 and an uneven one in between. */
    private static final float[] SCALES = {0.2f, 0.5f, 1f, 2f, 3.7f, 4f};
    /** x, y, width, height and corner radius: the map's diamond and its dark rim, a pill, a square, a slim bar. */
    private static final int[][] SHAPES =
            {{-3, -3, 6, 6, 1}, {-4, -4, 8, 8, 1}, {10, 20, 60, 16, 8}, {0, 0, 12, 12, 0}, {5, 5, 40, 3, 2}};

    @Test
    void vanillaRectangleCountsAsFrontFacing() {
        QuadBatch vanilla = new QuadBatch();
        vanilla.quad(0, 0, COLOR, 0, 4, COLOR, 6, 4, COLOR, 6, 0, COLOR);
        assertFrontFacing(vanilla, "the game's own order");
        assertEquals(24, area(vanilla), 1e-4);
    }

    @Test
    void everyFilledQuadIsWoundLikeVanilla() {
        for (int[] s : SHAPES) {
            for (float px : SCALES) {
                assertFrontFacing(QuadBatch.roundRect(s[0], s[1], s[2], s[3], s[4], COLOR, true, true, px),
                        name("fill", s, px));
                assertFrontFacing(QuadBatch.roundRect(s[0], s[1], s[2], s[3], s[4], COLOR, true, false, px),
                        name("fill, top corners only", s, px));
            }
        }
    }

    @Test
    void everyBorderQuadIsWoundLikeVanilla() {
        for (int[] s : SHAPES) {
            for (float px : SCALES) {
                assertFrontFacing(QuadBatch.roundBorder(s[0], s[1], s[2], s[3], s[4], COLOR, px),
                        name("border", s, px));
            }
        }
    }

    @Test
    void softEdgeIsOnePixelOnEverySide() {
        for (int[] s : SHAPES) {
            for (float px : SCALES) {
                assertBounds(QuadBatch.roundRect(s[0], s[1], s[2], s[3], s[4], COLOR, true, true, px), s, px, "fill");
                assertBounds(QuadBatch.roundBorder(s[0], s[1], s[2], s[3], s[4], COLOR, px), s, px, "border");
            }
        }
    }

    @Test
    void noPointIsPaintedTwice() {
        for (int[] s : SHAPES) {
            for (float px : SCALES) {
                assertPaintedOnce(QuadBatch.roundRect(s[0], s[1], s[2], s[3], s[4], COLOR, true, true, px),
                        s, name("fill", s, px));
                assertPaintedOnce(QuadBatch.roundBorder(s[0], s[1], s[2], s[3], s[4], COLOR, px),
                        s, name("border", s, px));
            }
        }
    }

    @Test
    void borderLeavesTheMiddleOpen() {
        QuadBatch border = QuadBatch.roundBorder(10, 20, 60, 16, 8, COLOR, 2f);
        assertEquals(0, timesPainted(border, 40.1, 28.1));
        assertEquals(1, timesPainted(border, 40.1, 20.5));
        assertEquals(1, timesPainted(QuadBatch.roundRect(10, 20, 60, 16, 8, COLOR, true, true, 2f), 40.1, 28.1));
    }

    private static String name(String what, int[] s, float px) {
        return what + " " + s[2] + "x" + s[3] + " radius " + s[4] + " at " + px + " px per unit";
    }

    /** Both triangles of every quad turn the way the game's rectangles do, or have no area to draw. */
    private static void assertFrontFacing(QuadBatch b, String what) {
        assertTrue(b.vertices > 0 && b.vertices % 4 == 0, what + ": no whole quads");
        for (int q = 0; q < b.vertices; q += 4) {
            assertTrue(turn(b, q, q + 1, q + 2) <= 1e-3 && turn(b, q + 2, q + 3, q) <= 1e-3,
                    what + ": quad " + q / 4 + " of " + b.vertices / 4 + " faces away");
        }
        assertTrue(area(b) > 0, what + ": nothing to draw");
    }

    private static void assertBounds(QuadBatch b, int[] s, float px, String what) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < b.vertices; i++) {
            minX = Math.min(minX, b.xy[i * 2]);
            maxX = Math.max(maxX, b.xy[i * 2]);
            minY = Math.min(minY, b.xy[i * 2 + 1]);
            maxY = Math.max(maxY, b.xy[i * 2 + 1]);
        }
        float f = 1f / px;
        assertEquals(s[0] - f, minX, 1e-3, name(what, s, px) + ": left");
        assertEquals(s[1] - f, minY, 1e-3, name(what, s, px) + ": top");
        assertEquals(s[0] + s[2] + f, maxX, 1e-3, name(what, s, px) + ": right");
        assertEquals(s[1] + s[3] + f, maxY, 1e-3, name(what, s, px) + ": bottom");
    }

    private static void assertPaintedOnce(QuadBatch b, int[] s, String what) {
        // steps that never land on a quad's own edge
        for (double x = s[0] - 2.013; x < s[0] + s[2] + 2; x += 0.3717) {
            for (double y = s[1] - 2.029; y < s[1] + s[3] + 2; y += 0.2931) {
                assertTrue(timesPainted(b, x, y) <= 1, what + ": painted twice at " + x + ", " + y);
            }
        }
    }

    /** How many triangles cover a point, whichever way they face. */
    private static int timesPainted(QuadBatch b, double x, double y) {
        int n = 0;
        for (int q = 0; q < b.vertices; q += 4) {
            if (covers(b, q, q + 1, q + 2, x, y)) n++;
            if (covers(b, q + 2, q + 3, q, x, y)) n++;
        }
        return n;
    }

    private static boolean covers(QuadBatch b, int i, int j, int k, double x, double y) {
        double a = side(b, i, j, x, y), c = side(b, j, k, x, y), d = side(b, k, i, x, y);
        return a > 1e-6 && c > 1e-6 && d > 1e-6 || a < -1e-6 && c < -1e-6 && d < -1e-6;
    }

    /** Below zero when the three corners run like top left, bottom left, bottom right (y points down). */
    private static double turn(QuadBatch b, int i, int j, int k) {
        return side(b, i, j, b.xy[k * 2], b.xy[k * 2 + 1]);
    }

    private static double side(QuadBatch b, int i, int j, double x, double y) {
        double ax = b.xy[i * 2], ay = b.xy[i * 2 + 1];
        return (b.xy[j * 2] - ax) * (y - ay) - (b.xy[j * 2 + 1] - ay) * (x - ax);
    }

    private static double area(QuadBatch b) {
        double sum = 0;
        for (int q = 0; q < b.vertices; q += 4) sum -= turn(b, q, q + 1, q + 2) + turn(b, q + 2, q + 3, q);
        return sum / 2;
    }
}
