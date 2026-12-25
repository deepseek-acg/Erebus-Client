package dev.erebus.client.render.brand;

import dev.erebus.client.render.brand.LogoGeometry.Glyph;
import dev.erebus.client.render.brand.LogoGeometry.MarkPart;
import dev.erebus.client.render.brand.LogoGeometry.Poly;

import java.util.ArrayList;
import java.util.List;

/**
 * Rasterises the logo's polygons into an image of coverage values, for textures painted once (the cape) rather
 * than drawn every frame. Kept free of the game so it can be tested.
 */
public final class LogoBitmap {
    private LogoBitmap() {
    }

    /** The sigil's body: spine and arms, without the ember. */
    public static Poly[] markBody() {
        List<Poly> out = new ArrayList<>();
        for (MarkPart part : LogoGeometry.MARK) if (!part.pop()) out.addAll(List.of(part.polys()));
        return out.toArray(Poly[]::new);
    }

    /** The sigil's floating ember. */
    public static Poly[] ember() {
        List<Poly> out = new ArrayList<>();
        for (MarkPart part : LogoGeometry.MARK) if (part.pop()) out.addAll(List.of(part.polys()));
        return out.toArray(Poly[]::new);
    }

    /** The wordmark's letters laid out on one line, cap height {@link LogoGeometry#CAP}, top at 0. */
    public static Poly[] wordmark() {
        List<Poly> out = new ArrayList<>();
        float x = 0f;
        for (Glyph glyph : LogoGeometry.WORDMARK) {
            for (Poly p : glyph.polys()) out.add(shifted(p, x));
            x += glyph.advance() + LogoGeometry.TRACKING;
        }
        return out.toArray(Poly[]::new);
    }

    /** {xMin, yMin, xMax, yMax} of the polygons, in logo units. */
    public static float[] bounds(Poly[] polys) {
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Poly p : polys) {
            for (int i = 0; i < p.xs().length; i++) {
                b[0] = Math.min(b[0], p.xs()[i]);
                b[1] = Math.min(b[1], p.ys()[i]);
                b[2] = Math.max(b[2], p.xs()[i]);
                b[3] = Math.max(b[3], p.ys()[i]);
            }
        }
        return b;
    }

    /**
     * How much of each pixel of a {@code w} by {@code h} image the polygons cover, 0 to 1, row by row. Logo point
     * (x, y) lands on pixel ({@code ox + x * scale}, {@code oy + y * scale}); each pixel is sampled on a
     * {@code samples} by {@code samples} grid, so the 45° cuts come out smooth instead of stepped.
     */
    public static float[] coverage(Poly[] polys, int w, int h, float ox, float oy, float scale, int samples) {
        float[] out = new float[w * h];
        float[] b = bounds(polys);
        int x0 = Math.max(0, (int) Math.floor(ox + b[0] * scale));
        int x1 = Math.min(w, (int) Math.ceil(ox + b[2] * scale));
        int y0 = Math.max(0, (int) Math.floor(oy + b[1] * scale));
        int y1 = Math.min(h, (int) Math.ceil(oy + b[3] * scale));
        float per = 1f / (samples * samples);
        for (int py = y0; py < y1; py++) {
            for (int px = x0; px < x1; px++) {
                int hits = 0;
                for (int sy = 0; sy < samples; sy++) {
                    float ly = (py + (sy + 0.5f) / samples - oy) / scale;
                    for (int sx = 0; sx < samples; sx++) {
                        float lx = (px + (sx + 0.5f) / samples - ox) / scale;
                        if (inside(polys, lx, ly)) hits++;
                    }
                }
                out[py * w + px] = hits * per;
            }
        }
        return out;
    }

    /** Non-zero winding over all the polygons, so strokes that overlap (the arms on the spine) stay solid. */
    static boolean inside(Poly[] polys, float x, float y) {
        int winding = 0;
        for (Poly p : polys) {
            float[] xs = p.xs(), ys = p.ys();
            for (int i = 0, n = xs.length; i < n; i++) {
                int j = i + 1 == n ? 0 : i + 1;
                if ((ys[i] <= y) == (ys[j] <= y)) continue;
                float cross = xs[i] + (y - ys[i]) * (xs[j] - xs[i]) / (ys[j] - ys[i]);
                if (cross > x) winding += ys[j] > ys[i] ? 1 : -1;
            }
        }
        return winding != 0;
    }

    private static Poly shifted(Poly p, float dx) {
        float[] xs = p.xs().clone();
        for (int i = 0; i < xs.length; i++) xs[i] += dx;
        return new Poly(xs, p.ys());
    }
}
