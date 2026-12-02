package dev.erebus.client.gui;

import dev.erebus.client.theme.MenuBackdrop;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Draws the animated, theme-colored backdrop behind the dashboard. Everything is built from a handful of soft
 * gradient ribbons, so a whole screen of motion costs only a few dozen quads instead of per-pixel work.
 */
public final class MenuBackdropRenderer {
    private static double time;
    private static long last = System.nanoTime();

    private MenuBackdropRenderer() {
    }

    /** Advances the animation clock once per frame. */
    public static void begin(Theme theme) {
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;
        if (theme.backdrop != MenuBackdrop.NONE && Anim.Animations.enabled()) {
            time += dt * Math.max(0.25f, theme.backdropSpeed);
        }
    }

    /** Draws the current backdrop into the given box; call {@link #begin(Theme)} once per frame first. */
    public static void draw(GuiGraphics g, Theme theme, int w, int h, float fade) {
        MenuBackdrop style = theme.backdrop;
        if (style == MenuBackdrop.NONE || w <= 0 || h <= 0) return;
        switch (style) {
            case FLOW -> flow(g, theme, w, h, fade);
            case PULSE -> pulse(g, theme, w, h, fade);
            case AURORA -> aurora(g, theme, w, h, fade);
            case SPARKS -> sparks(g, theme, w, h, fade);
            case GRID -> grid(g, theme, w, h, fade);
            default -> {
            }
        }
    }

    // ---------------------------------------------------------------- styles

    /** Wide silk ribbons drifting and swaying across the screen. */
    private static void flow(GuiGraphics g, Theme t, int w, int h, float fade) {
        for (int i = 0; i < 6; i++) {
            double p = i * 1.7;
            float x = (float) (w * 0.5 + Math.sin(time * 0.12 + p) * w * 0.55);
            float y = (float) (h * (0.08 + i * 0.17) + Math.sin(time * 0.22 + p * 1.3) * h * 0.10);
            float thick = (float) (h * (0.22 + 0.06 * Math.sin(time * 0.31 + p)));
            float angle = (float) (-0.38 + Math.sin(time * 0.09 + p) * 0.20);
            int color = (i % 2 == 0) ? t.accent() : t.accent2();
            ribbon(g, x, y, w * 2.6f, thick, angle, color, fade * (0.075f + 0.015f * (i % 3)));
        }
    }

    /** A soft glow that breathes in and out around the middle of the screen. */
    private static void pulse(GuiGraphics g, Theme t, int w, int h, float fade) {
        float breathe = (float) (0.5 + 0.5 * Math.sin(time * 1.05));
        float cx = w * 0.5f;
        float cy = (float) (h * 0.5 + Math.sin(time * 0.4) * h * 0.06);
        ribbon(g, cx, cy, w * 2.6f, h * (0.55f + 0.25f * breathe), 0f, t.accent(),
                fade * (0.09f + 0.10f * breathe));
        ribbon(g, cx, cy, w * 2.6f, h * (0.40f + 0.22f * breathe), 1.5708f, t.accent2(),
                fade * (0.07f + 0.08f * breathe));
        ribbon(g, cx, cy, w * 2.6f, h * 0.32f, 0.785f, t.accent(), fade * (0.05f + 0.05f * breathe));
    }

    /** Vertical curtains of light that lean and shimmer like an aurora. */
    private static void aurora(GuiGraphics g, Theme t, int w, int h, float fade) {
        for (int i = 0; i < 5; i++) {
            double p = i * 2.1;
            float angle = (float) (1.15 + Math.sin(time * 0.13 + p) * 0.18);
            float x = (float) (w * (0.12 + 0.19 * i) + Math.sin(time * 0.19 + p) * w * 0.04);
            float thick = (float) (h * (0.55 + 0.08 * Math.sin(time * 0.27 + p)));
            int color = (i % 2 == 0) ? t.accent() : t.accent2();
            ribbon(g, x, h * 0.5f, h * 2.6f, thick, angle, color, fade * 0.085f);
            ribbon(g, x, h * 0.5f, h * 2.6f, h * 0.10f, angle, color, fade * 0.06f);
        }
    }

    /** Slow embers rising and twinkling in the theme colors. */
    private static void sparks(GuiGraphics g, Theme t, int w, int h, float fade) {
        for (int i = 0; i < 30; i++) {
            float s = frac(i * 0.6180339f + 0.13f);
            float speed = 0.012f + frac(s * 7.31f) * 0.02f;
            float x = frac(s * 3.77f + (float) Math.sin(time * 0.21 + i) * 0.03f) * w;
            float y = (1f - frac(s * 11.13f + (float) (time * speed))) * h;
            float twinkle = 0.5f + 0.5f * (float) Math.sin(time * 2.2 + i * 1.9);
            int color = (i % 3 == 0) ? t.accent2() : t.accent();
            float a = fade * (0.16f + 0.34f * twinkle);
            int head = Colors.withAlpha(color, Math.round(Math.min(1f, a + 0.26f) * 255f));
            int tail = Colors.withAlpha(color, Math.round(a * 255f));
            int xi = Math.round(x);
            int yi = Math.round(y);
            int len = 7 + Math.round(frac(s * 5.9f) * 15);
            g.fillGradient(xi, yi - len, xi + 1, yi, Colors.withAlpha(color, 0), tail);
            g.fill(xi - 1, yi - 1, xi + 2, yi + 1, head);
        }
    }

    /** A perspective floor of lines sliding towards the viewer, under a glowing horizon. */
    private static void grid(GuiGraphics g, Theme t, int w, int h, float fade) {
        float horizon = h * 0.56f;
        int glow = Colors.withAlpha(t.accent(),
                Math.round(fade * (0.07f + 0.03f * (float) Math.sin(time * 0.8)) * 255f));
        int clear = Colors.withAlpha(t.accent(), 0);
        g.fillGradient(0, Math.round(horizon - h * 0.22f), w, Math.round(horizon), clear, glow);
        g.fillGradient(0, Math.round(horizon), w, Math.round(horizon + h * 0.10f), glow, clear);

        float scroll = frac((float) (time * 0.10));
        for (int i = 0; i < 14; i++) {
            float k = (i + scroll) / 14f;
            float y = horizon + (h - horizon) * k * k;
            int a = Math.round(fade * (0.015f + 0.09f * k) * 255f);
            g.fill(0, Math.round(y), w, Math.round(y) + 1, Colors.withAlpha(t.accent(), a));
        }
        float vx = w * 0.5f;
        float spread = frac((float) (time * 0.05));
        int lineColor = Colors.withAlpha(t.accent(), Math.round(fade * 0.055f * 255f));
        for (int i = -15; i <= 15; i++) {
            float bx = vx + (i + spread) * (w * 0.09f);
            float dx = bx - vx;
            float dy = h - horizon;
            float len = (float) Math.hypot(dx, dy);
            float angle = (float) Math.atan2(dy, dx);
            g.pose().pushMatrix();
            g.pose().translate(vx, horizon);
            g.pose().rotate(angle);
            g.fill(0, 0, Math.round(len), 1, lineColor);
            g.pose().popMatrix();
        }
    }

    // ---------------------------------------------------------------- helpers

    /**
     * A soft band of light through (cx, cy): full brightness along its center line, fading out towards both long
     * edges. Drawn as two gradient quads and rotated, so it stays smooth at any size.
     */
    private static void ribbon(GuiGraphics g, float cx, float cy, float len, float thick, float angle,
                               int color, float alpha) {
        if (alpha < 0.004f) return;
        int core = Colors.withAlpha(color, Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f));
        int clear = Colors.withAlpha(color, 0);
        int half = Math.max(1, Math.round(thick * 0.5f));
        int l = Math.round(len * 0.5f);
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate(angle);
        g.fillGradient(-l, -half, l, 0, clear, core);
        g.fillGradient(-l, 0, l, half, core, clear);
        g.pose().popMatrix();
    }

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }
}
