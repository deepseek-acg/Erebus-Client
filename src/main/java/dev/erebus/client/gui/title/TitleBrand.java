package dev.erebus.client.gui.title;

import dev.erebus.client.Erebus;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.brand.ErebusLogo;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.joml.Matrix3x2f;

import java.util.concurrent.ThreadLocalRandom;

/**
 * The Erebus moment on the game's title screen. A dark veil lifts off the whole menu, a horizon line opens from
 * behind the sigil, the sigil's blades fly into place, and the drawn wordmark rises and settles from wide to tight.
 * It plays whenever a title screen appears, lasts about a second and a half, and never takes input: the menu stays
 * usable underneath.
 *
 * <p>With the theme's animations off it draws the finished lockup straight away. The vanilla logo and splash are
 * hidden while this owns the title screen (see {@code LogoRendererMixin} and {@code SplashRendererMixin}); a splash
 * of its own, picked at random each time the title screen opens, sits at the wordmark's corner instead. The
 * buttons, version line and copyright are untouched. A standing scrim keeps the light wordmark readable over a noon
 * panorama as well as a night one.
 */
public final class TitleBrand {
    private TitleBrand() {
    }

    /** Height of the sigil's box at the default (unshrunk) size, in GUI units. */
    private static final float MARK = 54f;
    /** Cap height of the wordmark at the default size. */
    private static final float CAP = 20f;
    /** Seconds after which the entrance has fully settled. */
    private static final float SETTLE = 1.5f;

    /** The splash texts one is picked from, as written: 1.0.0, the first official release, has only its own. */
    private static final String[] SPLASHES = {"official release yey"};
    /** The usual splash texts, for {@link #SPLASHES} again after 1.0.0. */
    @SuppressWarnings("unused")
    private static final String[] USUAL_SPLASHES = {
            "We have like... three modules!",
            "W Claude client",
            "The enemy can't use you if you're useless",
            ":D",
            "Ram Altman is coming for you...",
            "I love Minecraft",
            "Someone should add better splash texts...",
            "Please help, I'm stuck in the basement",
            "Our modules are from Temu",
    };
    /** The game's splash yellow ({@code SplashManager.DEFAULT_STYLE}). */
    private static final Style SPLASH_STYLE = Style.EMPTY.withColor(0xFFFFFF00);

    private static java.lang.ref.WeakReference<TitleScreen> owner = new java.lang.ref.WeakReference<>(null);
    private static long started;
    private static Component splash;

    /**
     * Draws the standing scrim behind the menu. Call it after the panorama and before the screen's own drawing, so
     * the buttons and version line sit on top of it instead of being dimmed by the brand pass.
     */
    public static void backdrop(GuiGraphics g) {
        int w = g.guiWidth(), h = g.guiHeight();
        if (w <= 0 || h <= 0) return;
        Layout l = layout(h);
        // a scrim: the panorama swings from noon sky to dark cave, and the lockup has to read on both. Three matched
        // stops keep its depth behind the whole lockup, then fade it out below the wordmark; one gradient would be
        // spent before the light wordmark and a flat hold would band.
        int scrimTop = Colors.withAlpha(0x06040C, 153), scrimMid = Colors.withAlpha(0x06040C, 133);
        int scrimLow = Colors.withAlpha(0x06040C, 107), scrimClear = 0x00000000;
        int wordBottom = Math.min(h, Math.round(l.baseline));
        int hold = Math.min(h, Math.round(l.baseline + l.cap * 0.9f));
        int fade = Math.min(h, Math.round(hold + l.cap * 1.6f));
        Render2D.gradientV(g, 0, 0, w, wordBottom, scrimTop, scrimMid);
        Render2D.gradientV(g, 0, wordBottom, w, hold - wordBottom, scrimMid, scrimLow);
        Render2D.gradientV(g, 0, hold, w, fade - hold, scrimLow, scrimClear);
    }

    /** Draws the brand lockup over the title screen; call once at the end of its render. */
    public static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof TitleScreen screen)) return;
        if (screen != owner.get()) {
            owner = new java.lang.ref.WeakReference<>(screen);
            started = Util.getMillis();
            splash = Component.literal(SPLASHES[ThreadLocalRandom.current().nextInt(SPLASHES.length)])
                    .setStyle(SPLASH_STYLE);
        }
        int w = g.guiWidth(), h = g.guiHeight();
        if (w <= 0 || h <= 0) return;

        boolean motion = Anim.Animations.enabled();
        float t = motion ? Math.min(8f, (Util.getMillis() - started) / 1000f) : SETTLE;
        Theme theme = Erebus.theme();
        float deviceScale = mc.getWindow().getGuiScale();
        float cx = w * 0.5f;

        Layout l = layout(h);
        float top = l.top(), markSize = l.mark(), cap = l.cap(), baseline = l.baseline();

        // the veil: the menu starts a touch dark under the entrance and lifts as the logo lands
        float veil = 1f - easeOutCubic(t / 1.05f);
        if (motion && veil > 0.004f) {
            g.fill(0, 0, w, h, Colors.withAlpha(0x000000, Math.round(0.34f * veil * 255f)));
        }

        // the horizon: a hairline opening from behind the sigil, then thinning away
        float open = easeOutCubic(t / 0.75f);
        float line = 0.50f * open * (1f - easeOutCubic((t - 0.45f) / 0.85f));
        if (line > 0.004f) {
            int y = Math.round(top + markSize * 0.5f);
            int reach = Math.max(1, Math.round(w * 0.5f * open));
            int color = Colors.withAlpha(theme.accent(), Math.round(line * 255f));
            int clear = Colors.withAlpha(theme.accent(), 0);
            Render2D.gradientH(g, Math.round(cx) - reach, y, reach, 1, clear, color);
            Render2D.gradientH(g, Math.round(cx), y, reach, 1, color, clear);
        }

        // the sigil, then the name
        float markIn = motion ? clamp01((t - 0.08f) / 0.80f) : 1f;
        float wordIn = motion ? clamp01((t - 0.30f) / 0.85f) : 1f;
        float breathe = motion && t > 1.2f ? (float) Math.sin((t - 1.2f) * 2.1) * clamp01((t - 1.2f) / 0.4f) : 0f;
        ErebusLogo.mark(g, cx - markSize * 0.5f, top, markSize,
                Colors.lighten(theme.accent(), 0.08f), theme.accent2(), 1f, markIn, breathe, deviceScale);

        float tracking = cap * 0.14f * (1f - easeOutCubic(t / 1.05f));
        float wordWidth = ErebusLogo.wordmarkWidth(cap, tracking);
        // a font-like shadow under the name, so a bright sky never eats its thinner strokes
        ErebusLogo.wordmark(g, cx - wordWidth * 0.5f, baseline + 1.5f, cap,
                0x000000, 0x000000, 0.38f, tracking, wordIn, deviceScale);
        ErebusLogo.wordmark(g, cx - wordWidth * 0.5f, baseline, cap,
                Colors.lerp(theme.accent(), 0xFFFFFFFF, 0.55f),
                Colors.lerp(theme.accent2(), 0xFFFFFFFF, 0.45f),
                1f, tracking, wordIn, deviceScale);

        if (splash != null && !mc.options.hideSplashTexts().get()) {
            splash(g, mc, cx + wordWidth * 0.5f + cap * 0.35f, baseline - cap * 0.5f, wordIn);
        }
    }

    /**
     * The splash, drawn as the game draws its own ({@code SplashRenderer}): yellow, tilted 20°, pulsing, and scaled down
     * the longer it is. The game centres it on its wide logo's corner; this wordmark is too narrow for that (half the
     * text would cross the name), so it starts just past the wordmark's right edge and rises from there.
     */
    private static void splash(GuiGraphics g, Minecraft mc, float x, float y, float opacity) {
        if (opacity <= 0.004f) return;
        int width = mc.font.width(splash);
        ActiveTextCollector text = g.textRenderer();
        float pulse = 1.8f - Mth.abs(Mth.sin((Util.getMillis() % 1000L) / 1000f * (float) (Math.PI * 2)) * 0.1f);
        float scale = pulse * 100f / (width + 32);
        Matrix3x2f pose = new Matrix3x2f(text.defaultParameters().pose())
                .translate(x, y)
                .rotate((float) (-Math.PI / 9))
                .scale(scale);
        text.accept(TextAlignment.LEFT, 0, -4,
                text.defaultParameters().withOpacity(opacity).withPose(pose), splash);
    }

    /** The lockup's geometry for a window height: shrinks only if it would otherwise reach the first menu button. */
    private static Layout layout(int h) {
        float top = Math.max(14f, h * 0.06f);
        float room = h / 4f + 38f - top;
        float body = MARK + CAP * 1.35f;
        // leave a little air between the wordmark and the first menu button
        float k = Math.max(0.40f, Math.min(1f, (room - 12f) / body));
        float mark = MARK * k, cap = CAP * k;
        float baseline = top + mark + cap * 0.35f + cap;
        return new Layout(top, mark, cap, baseline);
    }

    private record Layout(float top, float mark, float cap, float baseline) {
    }

    private static float easeOutCubic(float t) {
        t = clamp01(t);
        float u = 1f - t;
        return 1f - u * u * u;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
