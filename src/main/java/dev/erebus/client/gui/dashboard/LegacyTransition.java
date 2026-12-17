package dev.erebus.client.gui.dashboard;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.brand.ErebusLogo;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;

/**
 * The cinematic that carries the dashboard between its modern and legacy sides.
 *
 * <p>It is one continuous shot rather than a screen fade: the window squeezes shut behind letterbox bars with lit
 * edges, the picture breaks into scanlines and a couple of torn bands, and at the narrowest point the frame cuts to a
 * title card — the Erebus sigil and wordmark, then the side being entered — before the slit opens again on the other
 * side. The dashboard flips its theme and pages exactly at the cut, so the change is never seen half-done.
 *
 * <p>Every band is placed from the clock ({@code t}) rather than left to run on its own, so the shot looks the same on
 * every machine and every frame rate. With the theme's Animations off it becomes a single clean cut, as every other
 * animation in the client does.
 */
final class LegacyTransition {
    /** How long the whole shot lasts, in seconds. */
    private static final float DURATION = 1.35f;
    /** Ink of the bars, the title card and the black between the sides. */
    private static final int BAR_INK = 0xFF050409;
    /** Bias of the title card: how shut the picture has to be before it is drawn. */
    private static final float CARD_FROM = 0.38f;

    private boolean running;
    private boolean toLegacy;
    /** 0 at the start, 0.5 at the cut, 1 at the end. */
    private float t;
    private boolean flipped;

    /** Whether a switch is playing (during which the dashboard takes no input). */
    boolean active() {
        return running;
    }

    /** The side that is being entered. */
    boolean toLegacy() {
        return toLegacy;
    }

    /** Starts a shot to the legacy side ({@code true}) or back to the modern one ({@code false}). */
    void start(boolean toLegacy) {
        if (running) return;
        this.running = true;
        this.toLegacy = toLegacy;
        this.t = 0f;
        this.flipped = false;
    }

    /**
     * Drops a shot that is still playing, leaving the side it was heading for unentered: the dashboard flips only at the
     * cut, so a shot that never reaches it changes nothing. Used when the window closes on top of it.
     */
    void cancel() {
        running = false;
        flipped = false;
        t = 0f;
    }

    /** How shut the picture is: 1 at the cut, 0 with the window open. */
    float close() {
        if (!running) return 0f;
        return t < 0.5f ? smooth(t / 0.5f) : 1f - smooth((t - 0.5f) / 0.5f);
    }

    /**
     * Advances the shot. Returns true on the single frame at which the dashboard must flip sides and rebuild — the cut,
     * where the picture is fully shut and the title card is at full strength.
     */
    boolean step(float dt) {
        if (!running) return false;
        if (!Anim.Animations.enabled()) { // no animation: one clean cut, no lingering overlay
            running = false;
            t = 0f;
            boolean cut = !flipped;
            flipped = true;
            return cut;
        }
        t += Math.max(0f, Math.min(0.1f, dt)) / DURATION;
        if (!flipped && t >= 0.5f) {
            flipped = true;
            return true;
        }
        if (t >= 1f) {
            running = false;
            t = 0f;
        }
        return false;
    }

    /** Draws the whole shot over the window, in the dashboard's design space. */
    void render(Ui ui, int w, int h, float deviceScale) {
        if (!running) return;
        float close = close();
        int accent = ui.theme.accent();
        int gold = ui.theme.accent2();
        int half = Math.round(h * 0.5f * close);
        int slitTop = half;
        int slitBottom = h - half;

        // the picture squeezes shut: two hard bars with a lit edge, and light spilling out of the slit between them
        ui.rect(0, 0, w, half, ui.fade(BAR_INK));
        ui.rect(0, h - half, w, half, ui.fade(BAR_INK));
        if (close > 0.02f && slitBottom > slitTop + 1) {
            Render2D.gradientV(ui.g, 0, slitTop, w, Math.min(22, slitBottom - slitTop),
                    Colors.mulAlpha(accent, 0.30f * close), Colors.withAlpha(accent, 0));
            Render2D.gradientV(ui.g, 0, Math.max(slitTop, slitBottom - 22), w, Math.min(22, slitBottom - slitTop),
                    Colors.withAlpha(accent, 0), Colors.mulAlpha(accent, 0.30f * close));
            ui.rect(0, slitTop, w, 1, ui.fade(Colors.mulAlpha(accent, 0.9f)));
            ui.rect(0, slitBottom - 1, w, 1, ui.fade(Colors.mulAlpha(gold, 0.9f)));
        }

        // scanlines and a rolling bright line over the whole window: the picture is being read, not just covered
        for (int y = 1; y < h; y += 3) {
            ui.rect(0, y, w, 1, Colors.withAlpha(0xFF000000, Math.round(34 * close)));
        }
        int roll = (int) ((t * 3.7f) % 1f * h);
        Render2D.gradientV(ui.g, 0, Math.max(0, roll - 26), w, 26, Colors.withAlpha(accent, 0), Colors.mulAlpha(accent, 0.10f * close));
        ui.rect(0, roll, w, 1, ui.fade(Colors.mulAlpha(accent, 0.45f * close)));

        // a few torn bands between the bars, each sliding on its own clock
        if (slitBottom - slitTop > 6) {
            for (int i = 0; i < 3; i++) {
                int bh = 1 + (i % 2);
                int by = slitTop + Math.round((slitBottom - slitTop) * (0.26f + 0.23f * i));
                int ox = Math.round((float) Math.sin(t * 41f + i * 2.3f) * 46f * close);
                int color = i == 1 ? gold : accent;
                ui.rect(Math.max(0, ox), by, w - Math.abs(ox), bh, Colors.withAlpha(color, Math.round(80 * close)));
            }
        }

        // grain: fixed once the clock is known, so it shivers instead of boiling
        if (close > 0.08f) {
            for (int i = 0; i < 38; i++) {
                int gx = Math.round(frac(i * 0.7548777f + t * 0.31f) * w);
                int gy = Math.round(frac(i * 0.5698403f + t * 0.83f) * h);
                ui.rect(gx, gy, 1, 1, Colors.withAlpha(accent, Math.round(26 * close)));
            }
        }

        // the title card, on the black between the sides
        float veil = smooth(clamp01((close - CARD_FROM) / (1f - CARD_FROM)));
        if (veil <= 0.01f) return;
        ui.rect(0, 0, w, h, Colors.withAlpha(BAR_INK, Math.round(255 * veil)));
        int text = Colors.mulAlpha(ui.theme.text(), veil);
        int acc = Colors.mulAlpha(accent, veil);
        int gld = Colors.mulAlpha(gold, veil);
        float cx = w * 0.5f;
        float cy = h * 0.5f;

        // a modern shot still shows the sigil the same way: the identity does not change with the side
        float cap = 15f;
        float mark = 28f;
        float lockW = ErebusLogo.lockupWidth(mark, cap);
        float top = cy - 26f;
        ErebusLogo.lockup(ui.g, cx - lockW * 0.5f, top, mark, cap, acc, gld, text, text, veil, deviceScale);

        String title = toLegacy ? "LEGACY" : "MODERN";
        int tracking = 4;
        int tw = spacedWidth(ui, title, tracking);
        // a hairline either side of the side's name, brighter towards it
        int ly = Math.round(cy + 8);
        Render2D.gradientH(ui.g, Math.round(cx - tw * 0.5f) - 74, ly + 4, 56, 1,
                Colors.withAlpha(accent, 0), acc);
        Render2D.gradientH(ui.g, Math.round(cx + tw * 0.5f) + 18, ly + 4, 56, 1, gld,
                Colors.withAlpha(gold, 0));
        ui.textSpaced(title, Math.round(cx - tw * 0.5f), ly, veil > 0.5f ? gld : acc, tracking);

    }

    private static int spacedWidth(Ui ui, String s, int extra) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            w += ui.width(String.valueOf(s.charAt(i)));
            if (i < s.length() - 1) w += extra;
        }
        return w;
    }

    private static float smooth(float v) {
        v = clamp01(v);
        return v * v * (3f - 2f * v);
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }
}
