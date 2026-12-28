package dev.erebus.client.render.brand;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.erebus.client.render.brand.LogoGeometry.Poly;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/**
 * Fills the logo's polygons straight into a {@link GuiGraphicsExtractor}: a small scanline rasteriser with non-zero winding,
 * so overlapping strokes join without seams. It samples on the screen-pixel grid (the caller passes the screen pixels
 * per GUI unit: the GUI scale, times any UI frame scale), so every edge quad is exactly one screen pixel and the
 * diagonal cuts get one pixel of coverage instead of uneven sub-pixel rows at GUI scales 2 and 3.
 *
 * <p>The spans are batched into a single mesh per piece (one for the sigil, one per letter) so a frame of logo costs
 * a few draw calls instead of hundreds of rectangle fills. The mesh carries the GUI's active scissor (and its bounds
 * are intersected with it), so the logo can also be drawn inside clipped panels.
 */
public final class LogoRaster {
    private LogoRaster() {
    }

    /**
     * Draws {@code polys} with their (0, 0) at ({@code ox}, {@code oy}) in GUI pixels, scaled by {@code scale}.
     * {@code from} colours the top (or left) of the box and {@code to} the bottom (or right).
     *
     * @param deviceScale screen pixels per GUI unit (the GUI scale, times any UI frame scale), clamped to 1..16 so
     *                    every cell lands on the framebuffer grid even with automatic GUI scales
     */
    public static void fill(GuiGraphicsExtractor g, Poly[] polys, float ox, float oy, float scale,
                            int from, int to, boolean horizontal,
                            float gx0, float gy0, float gx1, float gy1, float alpha, float deviceScale) {
        if (alpha <= 0.004f || polys.length == 0) return;
        int edgeCount = 0;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (Poly p : polys) {
            edgeCount += p.xs().length;
            for (int i = 0; i < p.xs().length; i++) {
                minX = Math.min(minX, p.xs()[i]);
                maxX = Math.max(maxX, p.xs()[i]);
                minY = Math.min(minY, p.ys()[i]);
                maxY = Math.max(maxY, p.ys()[i]);
            }
        }
        if (edgeCount < 3) return;
        float step = 1f / cellsPerGui(deviceScale);
        int yStart = (int) Math.floor((oy + minY * scale) / step);
        int yEnd = (int) Math.ceil((oy + maxY * scale) / step);
        if (yEnd <= yStart) return;

        float[] xs = new float[edgeCount];
        int[] dirs = new int[edgeCount];
        Batch batch = new Batch();
        for (int row = yStart; row < yEnd; row++) {
            float yc = (row + 0.5f) * step;
            int n = 0;
            for (Poly p : polys) {
                float[] px = p.xs(), py = p.ys();
                int m = px.length;
                for (int i = 0; i < m; i++) {
                    int j = i + 1 == m ? 0 : i + 1;
                    float x1 = ox + px[i] * scale, y1 = oy + py[i] * scale;
                    float x2 = ox + px[j] * scale, y2 = oy + py[j] * scale;
                    if ((y1 <= yc) == (y2 <= yc)) continue;
                    xs[n] = x1 + (yc - y1) * (x2 - x1) / (y2 - y1);
                    dirs[n] = y2 > y1 ? 1 : -1;
                    n++;
                }
            }
            if (n < 2) continue;
            sort(xs, dirs, n);
            int winding = 0;
            int runStart = -1;
            for (int i = 0; i < n - 1; i++) {
                winding += dirs[i];
                if (winding != 0) {
                    // edges inside an overlap (the arms over the spine) bound a run, not a gap: keep it whole
                    if (runStart < 0) runStart = i;
                } else if (runStart >= 0) {
                    span(batch, xs[runStart], xs[i], row, step, from, to, horizontal, gx0, gy0, gx1, gy1, alpha);
                    runStart = -1;
                }
            }
            if (runStart >= 0) {
                span(batch, xs[runStart], xs[n - 1], row, step, from, to, horizontal, gx0, gy0, gx1, gy1, alpha);
            }
        }
        if (batch.vertices == 0) return;

        float left = ox + minX * scale, top = oy + minY * scale;
        float width = Math.max(1f, (maxX - minX) * scale), height = Math.max(1f, (maxY - minY) * scale);
        ScreenRectangle box = new ScreenRectangle(Math.round(left) - 1, Math.round(top) - 1,
                Math.round(width) + 2, Math.round(height) + 2).transformMaxBounds(g.pose());
        ScreenRectangle scissor = dev.erebus.client.mixin.GuiGraphicsAccessor.scissor(g);
        if (scissor != null) box = scissor.intersection(box);
        if (box == null) return;
        dev.erebus.client.mixin.GuiGraphicsAccessor.addElement(g, new Mesh(new Matrix3x2f(g.pose()), batch, scissor, box));
    }

    /** Screen pixels per GUI unit, clamped to a sane sampling range for automatic GUI scales. */
    static float cellsPerGui(float deviceScale) {
        return Math.max(1f, Math.min(16f, deviceScale));
    }

    private static void span(Batch batch, float left, float right, int row, float step,
                             int from, int to, boolean horizontal,
                             float gx0, float gy0, float gx1, float gy1, float alpha) {
        if (right <= left) return;
        float a = left / step, b = right / step;
        int xa = (int) Math.floor(a), xb = (int) Math.floor(b);
        if (xa >= xb) {
            pixel(batch, xa, a, b, row, step, from, to, horizontal, gx0, gy0, gx1, gy1, alpha);
            return;
        }
        pixel(batch, xa, a, xa + 1, row, step, from, to, horizontal, gx0, gy0, gx1, gy1, alpha);
        if (xb - xa > 1) {
            float x0 = (xa + 1f) * step, x1 = xb * step;
            float y0 = row * step, y1 = (row + 1f) * step;
            batch.quad(x0, y0, x1, y1,
                    colorAt(from, to, horizontal, gx0, gy0, gx1, gy1, x0, y0),
                    colorAt(from, to, horizontal, gx0, gy0, gx1, gy1, x0, y1),
                    colorAt(from, to, horizontal, gx0, gy0, gx1, gy1, x1, y1),
                    colorAt(from, to, horizontal, gx0, gy0, gx1, gy1, x1, y0),
                    alpha);
        }
        pixel(batch, xb, xb, b, row, step, from, to, horizontal, gx0, gy0, gx1, gy1, alpha);
    }

    /** One screen pixel at the edge of a span, faded by how much of it the span covers. */
    private static void pixel(Batch batch, int x, float fromX, float toX, int row, float step,
                              int from, int to, boolean horizontal,
                              float gx0, float gy0, float gx1, float gy1, float alpha) {
        float coverage = toX - fromX;
        if (coverage <= 0.004f) return;
        float cx = (x + 0.5f) * step, cy = (row + 0.5f) * step;
        int color = colorAt(from, to, horizontal, gx0, gy0, gx1, gy1, cx, cy);
        batch.quad(x * step, row * step, (x + 1f) * step, (row + 1f) * step,
                color, color, color, color, alpha * coverage);
    }

    private static int colorAt(int from, int to, boolean horizontal,
                               float gx0, float gy0, float gx1, float gy1, float x, float y) {
        float t;
        if (horizontal) {
            t = gx1 == gx0 ? 0f : (x - gx0) / (gx1 - gx0);
        } else {
            t = gy1 == gy0 ? 0f : (y - gy0) / (gy1 - gy0);
        }
        return Colors.lerp(from, to, t);
    }

    /** Insertion sort of crossings by x; a row has only a handful of edges. */
    private static void sort(float[] xs, int[] dirs, int n) {
        for (int i = 1; i < n; i++) {
            float x = xs[i];
            int d = dirs[i];
            int j = i - 1;
            while (j >= 0 && xs[j] > x) {
                xs[j + 1] = xs[j];
                dirs[j + 1] = dirs[j];
                j--;
            }
            xs[j + 1] = x;
            dirs[j + 1] = d;
        }
    }

    /** Quads in GUI units, submitted as one mesh. */
    private static final class Batch {
        private float[] xy = new float[1024];
        private int[] colors = new int[512];
        private int vertices;

        void quad(float x0, float y0, float x1, float y1,
                  int topLeft, int bottomLeft, int bottomRight, int topRight, float alpha) {
            vertex(x0, y0, Colors.mulAlpha(topLeft, alpha));
            vertex(x0, y1, Colors.mulAlpha(bottomLeft, alpha));
            vertex(x1, y1, Colors.mulAlpha(bottomRight, alpha));
            vertex(x1, y0, Colors.mulAlpha(topRight, alpha));
        }

        private void vertex(float x, float y, int color) {
            int i = vertices++;
            if (i * 2 + 2 > xy.length) xy = java.util.Arrays.copyOf(xy, xy.length * 2);
            if (i + 1 > colors.length) colors = java.util.Arrays.copyOf(colors, colors.length * 2);
            xy[i * 2] = x;
            xy[i * 2 + 1] = y;
            colors[i] = color;
        }
    }

    /** One batched logo piece, drawn with the GUI's plain coloured pipeline. */
    private static final class Mesh implements GuiElementRenderState {
        private final Matrix3x2f pose;
        private final float[] xy;
        private final int[] colors;
        private final int vertices;
        private final @Nullable ScreenRectangle scissor;
        private final @Nullable ScreenRectangle bounds;

        private Mesh(Matrix3x2f pose, Batch batch, @Nullable ScreenRectangle scissor, @Nullable ScreenRectangle bounds) {
            this.pose = pose;
            this.xy = java.util.Arrays.copyOf(batch.xy, batch.vertices * 2);
            this.colors = java.util.Arrays.copyOf(batch.colors, batch.vertices);
            this.vertices = batch.vertices;
            this.scissor = scissor;
            this.bounds = bounds;
        }

        @Override
        public void buildVertices(VertexConsumer vc) {
            for (int i = 0; i < vertices; i++) {
                vc.addVertexWith2DPose(pose, xy[i * 2], xy[i * 2 + 1]).setColor(colors[i]);
            }
        }

        @Override
        public GuiPipeline pipeline() {
            return GuiPipeline.DEFAULT;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.noTexture();
        }

        @Override
        public @Nullable ScreenRectangle scissorArea() {
            return scissor;
        }

        @Override
        public @Nullable ScreenRectangle bounds() {
            return bounds;
        }
    }
}
