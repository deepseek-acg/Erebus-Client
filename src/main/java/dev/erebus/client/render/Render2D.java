package dev.erebus.client.render;

import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Low-level 2D shape drawing. Shapes are snapped to whole screen pixels and curved edges are blended over one
 * pixel, so they stay crisp and smooth at fractional GUI scales. Rotated, skewed or tiny poses use feathered
 * geometry instead of scanlines, so every edge stays smooth. Lines use the same anti-aliased geometry at any angle.
 */
public final class Render2D {
    private Render2D() {
    }

    public static void rect(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0 || Colors.alpha(color) == 0) return;
        if (!Shape2D.rect(g, x, y, w, h, color)) g.fill(x, y, x + w, y + h, color);
    }

    public static void gradientV(GuiGraphicsExtractor g, int x, int y, int w, int h, int top, int bottom) {
        if (w <= 0 || h <= 0) return;
        g.fillGradient(x, y, x + w, y + h, top, bottom);
    }

    public static void gradientH(GuiGraphicsExtractor g, int x, int y, int w, int h, int left, int right) {
        if (w <= 0 || h <= 0) return;
        if (left == right) {
            rect(g, x, y, w, h, left);
            return;
        }
        Shape2D.gradientH(g, x, y, w, h, left, right);
    }

    /** Anti-aliased line in GUI coordinates: solid core with a one-screen-pixel feathered edge on both sides. */
    public static void line(GuiGraphicsExtractor g, double x1, double y1, double x2, double y2, int color, double thickness) {
        if (Colors.alpha(color) == 0) return;
        Shape2D.line(g, x1, y1, x2, y2, color, thickness);
    }

    /** 1px rectangle outline. */
    public static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        rect(g, x, y, w, 1, color);
        rect(g, x, y + h - 1, w, 1, color);
        rect(g, x, y + 1, 1, h - 2, color);
        rect(g, x + w - 1, y + 1, 1, h - 2, color);
    }

    /** 1px dashed outline, used by the HUD editor. */
    public static void dashedOutline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color, int dash) {
        for (int i = 0; i < w; i += dash * 2) {
            int len = Math.min(dash, w - i);
            rect(g, x + i, y, len, 1, color);
            rect(g, x + i, y + h - 1, len, 1, color);
        }
        for (int i = 0; i < h; i += dash * 2) {
            int len = Math.min(dash, h - i);
            rect(g, x, y + i, 1, len, color);
            rect(g, x + w - 1, y + i, 1, len, color);
        }
    }

    public static void roundRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        roundRect(g, x, y, w, h, r, color, true, true);
    }

    /** Filled rounded rectangle. {@code roundTop}/{@code roundBottom} choose which corners are rounded. */
    public static void roundRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color, boolean roundTop, boolean roundBottom) {
        if (w <= 0 || h <= 0 || Colors.alpha(color) == 0) return;
        Shape2D.roundRect(g, x, y, w, h, r, color, roundTop, roundBottom);
    }

    /** 1px rounded border that does not overdraw the interior, so it works on translucent panels. */
    public static void roundRectBorder(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        if (w <= 1 || h <= 1 || Colors.alpha(color) == 0) return;
        Shape2D.roundBorder(g, x, y, w, h, r, color);
    }

    /** Soft drop shadow made of stacked translucent rounded rectangles. */
    public static void shadow(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int size, int color) {
        if (size <= 0 || Colors.alpha(color) == 0) return;
        int base = Colors.alpha(color);
        for (int i = size; i >= 1; i--) {
            float t = 1f - (i - 1) / (float) size;
            int a = Math.max(1, Math.round(base * t * t / size));
            roundRect(g, x - i, y - i + 2, w + i * 2, h + i * 2, r + i, Colors.withAlpha(color, a));
        }
    }

    public static void circle(GuiGraphicsExtractor g, int cx, int cy, int radius, int color) {
        roundRect(g, cx - radius, cy - radius, radius * 2, radius * 2, radius, color);
    }

    /** Checkerboard, used behind translucent color swatches. */
    public static void checker(GuiGraphicsExtractor g, int x, int y, int w, int h, int cell) {
        rect(g, x, y, w, h, 0xFFBDBDBD);
        for (int cy = 0; cy < h; cy += cell) {
            for (int cx = ((cy / cell) % 2) * cell; cx < w; cx += cell * 2) {
                rect(g, x + cx, y + cy, Math.min(cell, w - cx), Math.min(cell, h - cy), 0xFF7A7A7A);
            }
        }
    }

}
