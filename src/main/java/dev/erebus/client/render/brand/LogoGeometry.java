package dev.erebus.client.render.brand;

/**
 * The Erebus logo as plain geometry, with no game or drawing code in it, so the mark can be drawn at any size and
 * checked from a desktop preview.
 *
 * <p>The mark is a chiselled E monogram leaning forward, with an ember floating past the cut of its middle arm. The
 * wordmark is drawn from scratch too: monoline, angular capitals whose free ends are cut back at 45° like the mark's
 * arms, sheared forward so the name reads as moving.
 *
 * <p>Coordinates are logo units. The mark lives in a square {@link #BOX}; the wordmark sits on a cap height of
 * {@link #CAP} and grows to the right.
 */
public final class LogoGeometry {
    private LogoGeometry() {
    }

    /** A filled polygon, wound in one direction (the rasteriser fills where the winding is non-zero). */
    public record Poly(float[] xs, float[] ys) {
    }

    /**
     * One piece of the mark that assembles on its own: it starts {@code delay} seconds in, {@code dx}/{@code dy}
     * units away from where it belongs. A {@code pop} piece scales up from nothing instead of sliding.
     */
    public record MarkPart(float delay, float dx, float dy, boolean pop, Poly[] polys) {
    }

    /** A letter: its width and its strokes. */
    public record Glyph(float advance, Poly[] polys) {
    }

    /** Side of the mark's square design grid. */
    public static final float BOX = 100f;
    /** Cap height of the wordmark. */
    public static final float CAP = 14f;
    /** Space after every letter but the last, at normal tracking. */
    public static final float TRACKING = 2.8f;
    /** Centre of the floating ember in the mark's box; the pop scales around it. */
    public static final float EMBER_X = 75.5f, EMBER_Y = 50f;

    /** The solid pieces of the E and its ember, in drawing order (the ember last, so it is on top). */
    public static final MarkPart[] MARK = mark();
    /** The letters of EREBUS, left to right. */
    public static final Glyph[] WORDMARK = wordmark();
    /** Width of the whole wordmark at cap height {@link #CAP}, with normal tracking. */
    public static final float WORDMARK_WIDTH = width();

    private static float width() {
        float w = 0f;
        for (int i = 0; i < WORDMARK.length; i++) {
            w += WORDMARK[i].advance;
            if (i < WORDMARK.length - 1) w += TRACKING;
        }
        return w;
    }

    // ------------------------------------------------------------------ the mark

    private static MarkPart[] mark() {
        float lean = 0.055f, base = 87f;
        Poly spine = slanted(rect(18.5f, 13f, 30.5f, 87f), lean, base);
        // arms: the long ones end in a cut that rises, the short middle one in a cut that falls
        Poly top = slanted(poly(29f, 13f, 86f, 13f, 74f, 25.6f, 29f, 25.6f), lean, base);
        Poly middle = slanted(poly(29f, 43.7f, 66f, 43.7f, 54f, 56.3f, 29f, 56.3f), lean, base);
        Poly bottom = slanted(poly(29f, 74.4f, 86f, 74.4f, 74f, 87f, 29f, 87f), lean, base);
        // the ember: a diamond floating just past the middle arm, on the line its cut points at
        Poly ember = slanted(diamond(EMBER_X, EMBER_Y, 7f), lean, base);
        return new MarkPart[]{
                new MarkPart(0.00f, -14f, 0f, false, new Poly[]{spine}),
                new MarkPart(0.06f, 20f, -7f, false, new Poly[]{top}),
                new MarkPart(0.12f, 26f, 0f, false, new Poly[]{middle}),
                new MarkPart(0.17f, 20f, 7f, false, new Poly[]{bottom}),
                new MarkPart(0.34f, 0f, 0f, true, new Poly[]{ember}),
        };
    }

    // ------------------------------------------------------------------ the wordmark

    private static Glyph[] wordmark() {
        float slant = 0.075f;
        return new Glyph[]{
                glyph(8.1f, slant,
                        rect(0f, 0f, 2.6f, 14f),
                        blade(0f, 8.1f, 0f, 2.6f, 2.1f),
                        blade(0f, 7.3f, 5.7f, 8.3f, 2.1f),
                        blade(0f, 8.1f, 11.4f, 14f, 2.1f)),
                glyph(8.6f, slant,
                        rect(0f, 0f, 2.6f, 14f),
                        rect(0f, 0f, 8.2f, 2.6f),
                        rect(5.6f, 2.6f, 8.2f, 5.7f),
                        rect(0f, 5.7f, 8.2f, 8.3f),
                        poly(5.4f, 8.3f, 7.8f, 8.3f, 8.6f, 14f, 6.2f, 14f)),
                glyph(8.1f, slant,
                        rect(0f, 0f, 2.6f, 14f),
                        blade(0f, 8.1f, 0f, 2.6f, 2.1f),
                        blade(0f, 7.3f, 5.7f, 8.3f, 2.1f),
                        blade(0f, 8.1f, 11.4f, 14f, 2.1f)),
                glyph(8.6f, slant,
                        rect(0f, 0f, 2.6f, 14f),
                        rect(0f, 0f, 8.0f, 2.6f),
                        rect(5.4f, 2.6f, 8.0f, 5.5f),
                        rect(0f, 5.5f, 8.0f, 8.1f),
                        rect(5.4f, 8.1f, 8.0f, 11.4f),
                        rect(0f, 11.4f, 8.0f, 14f)),
                glyph(8.6f, slant,
                        rect(0f, 0f, 2.6f, 11.4f),
                        rect(6.0f, 0f, 8.6f, 11.4f),
                        poly(0f, 11.4f, 8.6f, 11.4f, 8.6f, 12.8f, 7.0f, 14f, 1.6f, 14f, 0f, 12.8f)),
                glyph(8.2f, slant,
                        blade(0f, 8.2f, 0f, 2.6f, 2.0f),
                        rect(0f, 2.6f, 2.6f, 5.7f),
                        rect(0f, 5.7f, 8.2f, 8.3f),
                        rect(5.6f, 8.3f, 8.2f, 11.4f),
                        poly(8.2f, 11.4f, 8.2f, 14f, 2.0f, 14f, 0f, 12.0f, 0f, 11.4f)),
        };
    }

    private static Glyph glyph(float advance, float slant, Poly... polys) {
        Poly[] out = new Poly[polys.length];
        for (int i = 0; i < polys.length; i++) out[i] = slanted(polys[i], slant, CAP);
        return new Glyph(advance, out);
    }

    /** A horizontal arm whose free right end is cut back at 45°, like the mark's arms. */
    private static Poly blade(float x0, float x1, float y0, float y1, float cut) {
        return poly(x0, y0, x1, y0, x1 - cut, y1, x0, y1);
    }

    // ------------------------------------------------------------------ shape helpers

    private static Poly rect(float x0, float y0, float x1, float y1) {
        return new Poly(new float[]{x0, x1, x1, x0}, new float[]{y0, y0, y1, y1});
    }

    /** A polygon from x, y pairs, clockwise; most are quads, but the letterforms' chamfered corners need five or six. */
    private static Poly poly(float... v) {
        int n = v.length / 2;
        float[] xs = new float[n], ys = new float[n];
        for (int i = 0; i < n; i++) {
            xs[i] = v[i * 2];
            ys[i] = v[i * 2 + 1];
        }
        return new Poly(xs, ys);
    }

    private static Poly diamond(float cx, float cy, float r) {
        return new Poly(new float[]{cx, cx + r, cx, cx - r}, new float[]{cy - r, cy, cy + r, cy});
    }

    /** Shears a polygon forward around {@code baseline}, so its top moves right. */
    private static Poly slanted(Poly p, float factor, float baseline) {
        float[] xs = p.xs().clone();
        for (int i = 0; i < xs.length; i++) xs[i] += (baseline - p.ys()[i]) * factor;
        return new Poly(xs, p.ys());
    }
}
