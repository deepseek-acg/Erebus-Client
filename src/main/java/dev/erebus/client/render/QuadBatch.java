package dev.erebus.client.render;

import dev.erebus.client.util.Colors;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Quads collected in local GUI units for one batched mesh, and the rounded shapes built from them. Free of the
 * client, so a unit test can check the geometry.
 *
 * <p>Every quad has to run top left, bottom left, bottom right, top right, as the game's own GUI rectangles do: the
 * GUI pipeline culls back faces, so a quad wound the other way is never drawn.
 */
final class QuadBatch {
    float[] xy = new float[64];
    int[] colors = new int[32];
    int vertices;

    void quad(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2,
              float x3, float y3, int c3) {
        vertex(x0, y0, c0);
        vertex(x1, y1, c1);
        vertex(x2, y2, c2);
        vertex(x3, y3, c3);
    }

    private void vertex(float x, float y, int color) {
        int i = vertices++;
        if (i * 2 + 2 > xy.length) xy = Arrays.copyOf(xy, xy.length * 2);
        if (i + 1 > colors.length) colors = Arrays.copyOf(colors, colors.length * 2);
        xy[i * 2] = x;
        xy[i * 2 + 1] = y;
        colors[i] = color;
    }

    /** Feathered fill for rotated, skewed or tiny poses; the edge gets one screen pixel of coverage falloff. */
    static QuadBatch roundRect(int x, int y, int w, int h, int r, int color,
                               boolean roundTop, boolean roundBottom, float px) {
        float f = 1f / px;
        float radius = Math.max(0f, Math.min(r, Math.min(w, h) / 2f));
        float[] radii = {roundTop ? radius : 0f, roundTop ? radius : 0f,
                roundBottom ? radius : 0f, roundBottom ? radius : 0f};
        int[] steps = steps(radii, px);
        List<Pt> inner = outline(x, y, w, h, radii, steps);
        float[] outerRadii = {radii[0] + f, radii[1] + f, radii[2] + f, radii[3] + f};
        List<Pt> outer = outline(x - f, y - f, w + 2 * f, h + 2 * f, outerRadii, steps);
        int clear = Colors.withAlpha(color, 0);
        double cx = x + w / 2.0, cy = y + h / 2.0;
        QuadBatch batch = new QuadBatch();
        int n = inner.size();
        for (int i = 0; i < n; i++) {
            Pt a = inner.get(i), b = inner.get((i + 1) % n);
            Pt oa = outer.get(i), ob = outer.get((i + 1) % n);
            // interior fan: one triangle (as a quad with a repeated corner) per outline edge;
            // the outline runs clockwise, so both quads take its points backwards or from the inside out
            batch.quad((float) cx, (float) cy, color, b.x, b.y, color, a.x, a.y, color, a.x, a.y, color);
            batch.quad(a.x, a.y, color, b.x, b.y, color, ob.x, ob.y, clear, oa.x, oa.y, clear);
        }
        return batch;
    }

    /** Feathered rounded outline for rotated, skewed or tiny poses. */
    static QuadBatch roundBorder(int x, int y, int w, int h, int r, int color, float px) {
        float f = 1f / px;
        float limit = Math.min(w, h) / 2f;
        float radius = Math.max(0f, Math.min(r, limit));
        float thickness = Math.min(Math.max(1f / px, 1f), limit * 0.9f);
        float ir = Math.max(0f, radius - thickness);
        float iw = w - 2f * thickness, ih = h - 2f * thickness;
        if (iw <= 0f || ih <= 0f) return roundRect(x, y, w, h, r, color, true, true, px);
        float[] radii = {radius, radius, radius, radius};
        int[] steps = steps(radii, px);
        List<Pt> outerEdge = outline(x, y, w, h, radii, steps);
        List<Pt> innerEdge = outline(x + thickness, y + thickness, iw, ih,
                new float[]{ir, ir, ir, ir}, steps);
        List<Pt> outerFeather = outline(x - f, y - f, w + 2 * f, h + 2 * f,
                new float[]{radius + f, radius + f, radius + f, radius + f}, steps);
        // the inner edge fades into the hole, which can be narrower than the fade itself
        float in = Math.min(f, Math.min(iw, ih) / 2f);
        float fr = Math.max(0f, ir - in);
        List<Pt> innerFeather = outline(x + thickness + in, y + thickness + in,
                iw - 2 * in, ih - 2 * in, new float[]{fr, fr, fr, fr}, steps);
        int clear = Colors.withAlpha(color, 0);
        QuadBatch batch = new QuadBatch();
        int n = outerEdge.size();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            Pt oe1 = outerEdge.get(i), oe2 = outerEdge.get(j);
            Pt ie1 = innerEdge.get(i), ie2 = innerEdge.get(j);
            Pt of1 = outerFeather.get(i), of2 = outerFeather.get(j);
            Pt if1 = innerFeather.get(i), if2 = innerFeather.get(j);
            // the outlines run clockwise, so each band goes along its inner side first
            batch.quad(oe1.x, oe1.y, color, oe2.x, oe2.y, color, of2.x, of2.y, clear, of1.x, of1.y, clear);
            batch.quad(ie1.x, ie1.y, color, ie2.x, ie2.y, color, oe2.x, oe2.y, color, oe1.x, oe1.y, color);
            batch.quad(if1.x, if1.y, clear, if2.x, if2.y, clear, ie2.x, ie2.y, color, ie1.x, ie1.y, color);
        }
        return batch;
    }

    private record Pt(float x, float y) {
    }

    private static int[] steps(float[] radii, float px) {
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) {
            double rpx = radii[i] * px;
            out[i] = radii[i] <= 0.01f ? 1 : Math.max(4, Math.min(24, (int) Math.ceil(Math.sqrt(rpx * 4))));
        }
        return out;
    }

    /** Clockwise rounded-rectangle outline in local GUI units; corner order TL, TR, BR, BL. */
    private static List<Pt> outline(float x, float y, float w, float h, float[] radii, int[] steps) {
        List<Pt> pts = new ArrayList<>();
        float[] cx = {x + radii[0], x + w - radii[1], x + w - radii[2], x + radii[3]};
        float[] cy = {y + radii[0], y + radii[1], y + h - radii[2], y + h - radii[3]};
        double[] start = {Math.PI, Math.PI * 1.5, 0, Math.PI * 0.5};
        for (int c = 0; c < 4; c++) {
            int n = steps[c];
            for (int k = 0; k <= n; k++) {
                double a = start[c] + (Math.PI * 0.5) * k / n;
                pts.add(new Pt((float) (cx[c] + radii[c] * Math.cos(a)),
                        (float) (cy[c] + radii[c] * Math.sin(a))));
            }
        }
        return pts;
    }
}
