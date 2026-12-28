package dev.erebus.client.render.brand;

import dev.erebus.client.render.brand.LogoGeometry.Glyph;
import dev.erebus.client.render.brand.LogoGeometry.MarkPart;
import dev.erebus.client.render.brand.LogoGeometry.Poly;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Draws the Erebus logo: the sigil (which can assemble itself), the drawn wordmark (which can rise into place), and
 * the two as one lockup for the dashboard's brand bar.
 *
 * <p>The eager path ({@code assemble} at 1) rasterises the whole sigil in one go, so the arms and spine are a single
 * filled run rather than separate translucent pieces meeting at a hairline.
 */
public final class ErebusLogo {
    private ErebusLogo() {
    }

    /** Width of the wordmark at {@code cap} height, with normal tracking. */
    public static float wordmarkWidth(float cap) {
        return wordmarkWidth(cap, 0f);
    }

    /** Width of the wordmark at {@code cap} height with {@code tracking} extra pixels between letters. */
    public static float wordmarkWidth(float cap, float tracking) {
        return LogoGeometry.WORDMARK_WIDTH * cap / LogoGeometry.CAP
                + tracking * (LogoGeometry.WORDMARK.length - 1);
    }

    /**
     * Draws the sigil in a {@code size} box with its top-left at ({@code left}, {@code top}).
     *
     * @param assemble    0 to 1: below 1 the blades fly in, one after another
     * @param emberPulse  -1 to 1: a gentle breathing of the floating ember
     * @param deviceScale screen pixels per GUI unit (see {@link LogoRaster#fill})
     */
    public static void mark(GuiGraphicsExtractor g, float left, float top, float size,
                            int from, int to, float alpha, float assemble, float emberPulse, float deviceScale) {
        float scale = size / LogoGeometry.BOX;
        MarkPart[] parts = LogoGeometry.MARK;
        float pulse = 1f + 0.10f * emberPulse;

        if (assemble >= 0.999f) {
            Poly[] body = new Poly[parts.length];
            MarkPart ember = null;
            int n = 0;
            for (MarkPart part : parts) {
                if (part.pop()) ember = part;
                else body[n++] = part.polys()[0];
            }
            LogoRaster.fill(g, java.util.Arrays.copyOf(body, n), left, top, scale,
                    from, to, false, left, top, left, top + size, alpha, deviceScale);
            if (ember != null) {
                LogoRaster.fill(g, scaled(ember.polys(), LogoGeometry.EMBER_X, LogoGeometry.EMBER_Y, pulse), left, top, scale,
                        emberColor(from, to), emberColor(from, to), false,
                        left, top, left, top + size, alpha, deviceScale);
            }
            return;
        }

        for (MarkPart part : parts) {
            float p = smooth((assemble - part.delay()) / 0.62f);
            if (p <= 0f) continue;
            float ox = left + (1f - p) * part.dx() * scale;
            float oy = top + (1f - p) * part.dy() * scale;
            Poly[] polys = part.polys();
            float a = alpha;
            int colorFrom = from, colorTo = to;
            if (part.pop()) {
                polys = scaled(polys, LogoGeometry.EMBER_X, LogoGeometry.EMBER_Y, easeOutBack(p) * pulse);
                a *= Math.min(1f, p * 1.4f);
                colorFrom = colorTo = emberColor(from, to);
            } else {
                a *= Math.min(1f, p * 1.7f);
            }
            LogoRaster.fill(g, polys, ox, oy, scale, colorFrom, colorTo, false,
                    left, top, left, top + size, a, deviceScale);
        }
    }

    /**
     * Draws the wordmark with its baseline at {@code baseline}.
     *
     * @param tracking extra pixels between letters (the entrance starts wide and closes in)
     * @param assemble 0 to 1: letters rise from below, one after another
     * @param deviceScale screen pixels per GUI unit (see {@link LogoRaster#fill})
     */
    public static void wordmark(GuiGraphicsExtractor g, float left, float baseline, float cap,
                                int from, int to, float alpha, float tracking, float assemble,
                                float deviceScale) {
        float scale = cap / LogoGeometry.CAP;
        float x = left;
        float width = wordmarkWidth(cap, tracking);
        Glyph[] letters = LogoGeometry.WORDMARK;
        for (int i = 0; i < letters.length; i++) {
            Glyph letter = letters[i];
            float p = assemble >= 0.999f ? 1f : smooth((assemble - i * 0.055f) / 0.55f);
            float a = alpha * Math.min(1f, p * 1.8f);
            if (a > 0.004f) {
                float rise = (1f - p) * cap * 0.9f;
                LogoRaster.fill(g, letter.polys(), x, baseline - cap + rise, scale,
                        from, to, true, left, baseline - cap, left + width, baseline, a, deviceScale);
            }
            x += letter.advance() * scale + LogoGeometry.TRACKING * scale + tracking;
        }
    }

    /** Extra space between the mark and the wordmark, as a fraction of the wordmark's cap height. */
    private static final float LOCKUP_GAP = 0.42f;

    /** Width of a whole lockup at {@code markSize} and {@code cap}, for centring it before it is drawn. */
    public static float lockupWidth(float markSize, float cap) {
        return markSize + cap * LOCKUP_GAP + wordmarkWidth(cap);
    }

    /** Draws the sigil and wordmark side by side, centred on {@code centerY}; returns the width used. */
    public static float lockup(GuiGraphicsExtractor g, float left, float centerY, float markSize, float cap,
                               int markFrom, int markTo, int wordFrom, int wordTo, float alpha,
                               float deviceScale) {
        float gap = cap * LOCKUP_GAP;
        float wordLeft = left + markSize + gap;
        mark(g, left, centerY - markSize * 0.5f, markSize, markFrom, markTo, alpha, 1f, 0f, deviceScale);
        wordmark(g, wordLeft, centerY + cap * 0.5f, cap, wordFrom, wordTo, alpha, 0f, 1f, deviceScale);
        return markSize + gap + wordmarkWidth(cap);
    }

    /** The ember reads as a spark, a step lighter than the metal of the sigil around it. */
    public static int emberColor(int from, int to) {
        return Colors.lighten(Colors.lerp(from, to, 0.5f), 0.45f);
    }

    private static float smooth(float t) {
        t = clamp01(t);
        return t * t * (3f - 2f * t);
    }

    private static float easeOutBack(float t) {
        t = clamp01(t);
        float c1 = 1.10f, c3 = c1 + 1f;
        return 1f + c3 * (t - 1f) * (t - 1f) * (t - 1f) + c1 * (t - 1f) * (t - 1f);
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static Poly[] scaled(Poly[] polys, float cx, float cy, float k) {
        Poly[] out = new Poly[polys.length];
        for (int i = 0; i < polys.length; i++) {
            Poly p = polys[i];
            float[] xs = new float[p.xs().length];
            float[] ys = new float[p.ys().length];
            for (int j = 0; j < xs.length; j++) {
                xs[j] = cx + (p.xs()[j] - cx) * k;
                ys[j] = cy + (p.ys()[j] - cy) * k;
            }
            out[i] = new Poly(xs, ys);
        }
        return out;
    }
}
