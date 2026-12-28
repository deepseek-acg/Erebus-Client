package dev.erebus.client.gui.dashboard;

import dev.erebus.client.render.brand.ErebusLogo;
import dev.erebus.client.render.brand.LogoGeometry.Poly;
import dev.erebus.client.render.brand.LogoRaster;
import dev.erebus.client.terminal.EasterEggs;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws the terminal's shows over the whole window: sesame seeds from the top, or the logo for a blink. */
final class EggShow {
    /** Seconds the logo is up, fading in and out included. */
    private static final float LOGO_LASTS = 0.5f;
    private static final float LOGO_IN = 0.06f;
    private static final float LOGO_OUT = 0.18f;

    /** A seed's outline, tip up, one unit from its middle to the tip. */
    private static final float[] SEED_X =
            {0f, 0.26f, 0.48f, 0.56f, 0.44f, 0.18f, -0.18f, -0.44f, -0.56f, -0.48f, -0.26f};
    private static final float[] SEED_Y =
            {-1f, -0.6f, -0.15f, 0.3f, 0.66f, 0.84f, 0.84f, 0.66f, 0.3f, -0.15f, -0.6f};

    private EggShow() {
    }

    /** Draws what the terminal was asked to show, if it's still going. {@code deviceScale}: pixels per GUI unit. */
    static void render(GuiGraphicsExtractor g, Theme theme, float deviceScale) {
        EasterEggs.Show show = EasterEggs.show();
        if (show == EasterEggs.Show.NONE) return;
        float t = EasterEggs.showSeconds();
        if (t >= (show == EasterEggs.Show.SESAME ? SesameRain.LASTS : LOGO_LASTS)) return;
        g.nextStratum(); // over everything the dashboard drew, its text too
        if (show == EasterEggs.Show.SESAME) sesame(g, t, deviceScale);
        else logo(g, theme, t, deviceScale);
    }

    private static void sesame(GuiGraphicsExtractor g, float t, float deviceScale) {
        for (int i = 0; i < SesameRain.SEEDS; i++) {
            SesameRain.Seed s = SesameRain.at(i, t);
            if (s == null) continue;
            float cos = (float) Math.cos(s.angle()), sin = (float) Math.sin(s.angle());
            float[] xs = new float[SEED_X.length], ys = new float[SEED_X.length];
            for (int k = 0; k < xs.length; k++) {
                xs[k] = SEED_X[k] * cos - SEED_Y[k] * sin;
                ys[k] = SEED_X[k] * sin + SEED_Y[k] * cos;
            }
            float x = s.x() * g.guiWidth(), y = s.y() * g.guiHeight();
            LogoRaster.fill(g, new Poly[]{new Poly(xs, ys)}, x, y, s.size(),
                    s.black() ? 0xFF4A423B : 0xFFF6E7C1, s.black() ? 0xFF1E1A17 : 0xFFD3B174, false,
                    x, y - s.size(), x, y + s.size(), 1f, deviceScale);
        }
    }

    private static void logo(GuiGraphicsExtractor g, Theme theme, float t, float deviceScale) {
        float a = Math.max(0f, Math.min(1f, Math.min(t / LOGO_IN, (LOGO_LASTS - t) / LOGO_OUT)));
        int w = g.guiWidth(), h = g.guiHeight();
        g.fill(0, 0, w, h, Colors.withAlpha(0x06040C, Math.round(0xD8 * a)));
        // as big as fits: the sigil over the name, sized by whichever side of the window runs out first
        float mark = Math.min(h * 0.66f, w * 0.5f);
        float cap = Math.min(mark * 0.24f, w * 0.9f / ErebusLogo.wordmarkWidth(1f));
        float top = (h - mark - cap) * 0.5f; // the sigil's box has room of its own at the bottom, so no gap
        ErebusLogo.mark(g, (w - mark) * 0.5f, top, mark, theme.accent(), theme.accent2(), a, 1f, 0f, deviceScale);
        ErebusLogo.wordmark(g, (w - ErebusLogo.wordmarkWidth(cap)) * 0.5f, top + mark + cap, cap,
                Colors.lerp(theme.accent(), 0xFFFFFFFF, 0.55f), Colors.lerp(theme.accent2(), 0xFFFFFFFF, 0.45f),
                a, 0f, 1f, deviceScale);
    }
}
