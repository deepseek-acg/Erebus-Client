package dev.erebus.client.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.erebus.client.util.Colors;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/**
 * Draws rectangles, rounded shapes and anti-aliased lines. When the current pose is unrotated and uniform, shapes
 * snap to whole screen pixels and curved edges blend over one pixel. Rotated, skewed or tiny poses are drawn as
 * tessellated geometry with a one-pixel feathered edge, so there is never a rough scanline fallback. Lines use the
 * same feathered geometry and stay smooth at any angle.
 */
final class Shape2D {
    private Shape2D() {
    }

    /** Filled rounded rectangle in GUI coordinates. {@code roundTop}/{@code roundBottom} pick which corners curve. */
    static boolean roundRect(GuiGraphics g, int x, int y, int w, int h, int r, int color,
                             boolean roundTop, boolean roundBottom) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return false;
        Geometry geo = Geometry.begin(g, x, y, w, h);
        if (geo == null) return generalRoundRect(g, x, y, w, h, r, color, roundTop, roundBottom);
        float radius = Math.min(r * geo.ppu, Math.min(geo.right - geo.left, geo.bottom - geo.top) / 2f);
        geo.fill(roundTop ? radius : 0f, roundBottom ? radius : 0f, color);
        geo.submit(g);
        return true;
    }

    /** One-unit rounded outline, drawn only where the border is so translucent interiors are not overpainted. */
    static boolean roundBorder(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        if (w <= 1 || h <= 1 || (color >>> 24) == 0) return false;
        Geometry geo = Geometry.begin(g, x, y, w, h);
        if (geo == null) return generalRoundBorder(g, x, y, w, h, r, color);
        float radius = Math.min(r * geo.ppu, Math.min(geo.right - geo.left, geo.bottom - geo.top) / 2f);
        geo.ring(radius, color);
        geo.submit(g);
        return true;
    }

    /** Horizontal two-colour gradient snapped to whole pixels; the GPU interpolates, so there are no bands. */
    static boolean gradientH(GuiGraphics g, int x, int y, int w, int h, int leftColor, int rightColor) {
        if (w <= 0 || h <= 0) return false;
        Geometry geo = Geometry.begin(g, x, y, w, h);
        if (geo == null) {
            Matrix3x2f pose = new Matrix3x2f(g.pose());
            Batch batch = new Batch();
            batch.quad(x, y, leftColor, x, y + h, leftColor, x + w, y + h, rightColor, x + w, y, rightColor);
            return submit(g, pose, batch, x, y, w, h);
        }
        geo.quadColors(leftColor, leftColor, rightColor, rightColor);
        geo.submit(g);
        return true;
    }

    /** Plain rectangle snapped to whole pixels. */
    static boolean rect(GuiGraphics g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return false;
        Geometry geo = Geometry.begin(g, x, y, w, h);
        if (geo == null) {
            Matrix3x2f pose = new Matrix3x2f(g.pose());
            Batch batch = new Batch();
            batch.quad(x, y, color, x, y + h, color, x + w, y + h, color, x + w, y, color);
            return submit(g, pose, batch, x, y, w, h);
        }
        geo.quad(geo.left, geo.top, geo.right, geo.bottom, color);
        geo.submit(g);
        return true;
    }

    /**
     * Anti-aliased thick line from (x1,y1) to (x2,y2) in the current GUI pose. The line has a solid core and a
     * one-screen-pixel feathered edge on each side, so diagonal lines stay smooth instead of stepping by pixels.
     */
    static boolean line(GuiGraphics g, double x1, double y1, double x2, double y2, int color, double thickness) {
        if ((color >>> 24) == 0) return false;
        double dx = x2 - x1, dy = y2 - y1;
        double len = Math.hypot(dx, dy);
        if (len < 1e-4) return false;
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        float px = pxPerUnit(g, pose);
        if (px <= 0.01f) return false;
        double f = 1.0 / px; // one screen pixel in local GUI units
        double half = Math.max(thickness, 1.0 / px) * 0.5;
        double outerHalf = half + f * 0.5;
        double innerHalf = Math.max(outerHalf * 0.3, half - f * 0.5);
        double ux = dx / len, uy = dy / len;
        double nx = -uy, ny = ux;
        int clear = Colors.withAlpha(color, 0);
        Batch batch = new Batch();
        // each side gets a gradient band plus a solid core, so both edges are feathered evenly
        double il1x = x1 + nx * innerHalf, il1y = y1 + ny * innerHalf;
        double ir1x = x1 - nx * innerHalf, ir1y = y1 - ny * innerHalf;
        double ol1x = x1 + nx * outerHalf, ol1y = y1 + ny * outerHalf;
        double or1x = x1 - nx * outerHalf, or1y = y1 - ny * outerHalf;
        double il2x = x2 + nx * innerHalf, il2y = y2 + ny * innerHalf;
        double ir2x = x2 - nx * innerHalf, ir2y = y2 - ny * innerHalf;
        double ol2x = x2 + nx * outerHalf, ol2y = y2 + ny * outerHalf;
        double or2x = x2 - nx * outerHalf, or2y = y2 - ny * outerHalf;
        batch.quad((float) ol1x, (float) ol1y, clear, (float) ol2x, (float) ol2y, clear,
                (float) il2x, (float) il2y, color, (float) il1x, (float) il1y, color);
        batch.quad((float) il1x, (float) il1y, color, (float) il2x, (float) il2y, color,
                (float) ir2x, (float) ir2y, color, (float) ir1x, (float) ir1y, color);
        batch.quad((float) ir1x, (float) ir1y, color, (float) ir2x, (float) ir2y, color,
                (float) or2x, (float) or2y, clear, (float) or1x, (float) or1y, clear);
        double minX = Math.min(x1, x2) - outerHalf - 2, minY = Math.min(y1, y2) - outerHalf - 2;
        double maxX = Math.max(x1, x2) + outerHalf + 2, maxY = Math.max(y1, y2) + outerHalf + 2;
        return submit(g, pose, batch, (float) minX, (float) minY, (float) (maxX - minX), (float) (maxY - minY));
    }

    private static float pxPerUnit(GuiGraphics g, Matrix3x2f pose) {
        float sx = (float) Math.hypot(pose.m00(), pose.m01());
        float sy = (float) Math.hypot(pose.m10(), pose.m11());
        float s = Math.min(sx, sy);
        if (s <= 1e-4f) return 0;
        return s * Minecraft.getInstance().getWindow().getGuiScale();
    }

    /** Feathered fill for rotated, skewed or tiny poses; the edge gets one screen pixel of coverage falloff. */
    private static boolean generalRoundRect(GuiGraphics g, int x, int y, int w, int h, int r, int color,
                                            boolean roundTop, boolean roundBottom) {
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        float px = pxPerUnit(g, pose);
        if (px <= 0.001f) return false;
        float f = 1f / px;
        float radius = Math.max(0f, Math.min(r, Math.min(w, h) / 2f));
        float[] radii = {roundTop ? radius : 0f, roundTop ? radius : 0f,
                roundBottom ? radius : 0f, roundBottom ? radius : 0f};
        int[] steps = steps(radii, px);
        List<Pt> inner = outline(x, y, w, h, radii, steps);
        float[] outerRadii = {radii[0] + f, radii[1] + f, radii[2] + f, radii[3] + f};
        List<Pt> outer = outline(x - f, y - f, w + 2f, h + 2f, outerRadii, steps);
        int clear = Colors.withAlpha(color, 0);
        double cx = x + w / 2.0, cy = y + h / 2.0;
        Batch batch = new Batch();
        int n = inner.size();
        for (int i = 0; i < n; i++) {
            Pt a = inner.get(i), b = inner.get((i + 1) % n);
            Pt oa = outer.get(i), ob = outer.get((i + 1) % n);
            // interior fan: one triangle (as a quad with a repeated corner) per outline edge
            batch.quad((float) cx, (float) cy, color, a.x, a.y, color, b.x, b.y, color, b.x, b.y, color);
            batch.quad(a.x, a.y, color, oa.x, oa.y, clear, ob.x, ob.y, clear, b.x, b.y, color);
        }
        return submit(g, pose, batch, x - f - 1, y - f - 1, w + 2f + 2, h + 2f + 2);
    }

    /** Feathered rounded outline for rotated, skewed or tiny poses. */
    private static boolean generalRoundBorder(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        float px = pxPerUnit(g, pose);
        if (px <= 0.001f) return false;
        float f = 1f / px;
        float limit = Math.min(w, h) / 2f;
        float radius = Math.max(0f, Math.min(r, limit));
        float thickness = Math.min(Math.max(1f / px, 1f), limit * 0.9f);
        float ir = Math.max(0f, radius - thickness);
        float iw = w - 2f * thickness, ih = h - 2f * thickness;
        if (iw <= 0f || ih <= 0f) return generalRoundRect(g, x, y, w, h, r, color, true, true);
        float[] radii = {radius, radius, radius, radius};
        int[] steps = steps(radii, px);
        List<Pt> outerEdge = outline(x, y, w, h, radii, steps);
        List<Pt> innerEdge = outline(x + thickness, y + thickness, iw, ih,
                new float[]{ir, ir, ir, ir}, steps);
        List<Pt> outerFeather = outline(x - f, y - f, w + 2f, h + 2f,
                new float[]{radius + f, radius + f, radius + f, radius + f}, steps);
        List<Pt> innerFeather = outline(x + thickness - f, y + thickness - f,
                iw + 2f, ih + 2f, new float[]{ir + f, ir + f, ir + f, ir + f}, steps);
        int clear = Colors.withAlpha(color, 0);
        Batch batch = new Batch();
        int n = outerEdge.size();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            Pt oe1 = outerEdge.get(i), oe2 = outerEdge.get(j);
            Pt ie1 = innerEdge.get(i), ie2 = innerEdge.get(j);
            Pt of1 = outerFeather.get(i), of2 = outerFeather.get(j);
            Pt if1 = innerFeather.get(i), if2 = innerFeather.get(j);
            batch.quad(of1.x, of1.y, clear, of2.x, of2.y, clear, oe2.x, oe2.y, color, oe1.x, oe1.y, color);
            batch.quad(oe1.x, oe1.y, color, oe2.x, oe2.y, color, ie2.x, ie2.y, color, ie1.x, ie1.y, color);
            batch.quad(ie1.x, ie1.y, color, ie2.x, ie2.y, color, if2.x, if2.y, clear, if1.x, if1.y, clear);
        }
        return submit(g, pose, batch, x - f - 1, y - f - 1, w + 2f + 2, h + 2f + 2);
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

    private static boolean submit(GuiGraphics g, Matrix3x2f pose, Batch batch, float x, float y, float w, float h) {
        if (batch.vertices == 0) return false;
        ScreenRectangle bounds = new ScreenRectangle(Math.round(x) - 1, Math.round(y) - 1, Math.round(w) + 2,
                Math.round(h) + 2).transformMaxBounds(pose);
        ScreenRectangle scissor = g.scissorStack.peek();
        if (scissor != null) bounds = scissor.intersection(bounds);
        if (bounds == null) return false;
        g.guiRenderState.submitGuiElement(new Mesh(pose, batch.xy, batch.colors, batch.vertices, scissor, bounds));
        return true;
    }

    /** Quads collected in local GUI units for one batched mesh. */
    private static final class Batch {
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
            if (i * 2 + 2 > xy.length) xy = java.util.Arrays.copyOf(xy, xy.length * 2);
            if (i + 1 > colors.length) colors = java.util.Arrays.copyOf(colors, colors.length * 2);
            xy[i * 2] = x;
            xy[i * 2 + 1] = y;
            colors[i] = color;
        }
    }

    /** One shape's quads, collected per draw call so the GUI batches them like any other element. */
    private static final class Geometry {
        final Matrix3x2f pose;
        final float ppu;
        private final float originX;
        private final float originY;
        private final int rectX;
        private final int rectY;
        private final int rectW;
        private final int rectH;
        final int left;
        final int top;
        final int right;
        final int bottom;
        private float[] xy = new float[2 * 4 * 4];
        private int[] colors = new int[4 * 4];
        private int vertices;

        private Geometry(Matrix3x2f pose, float ppu, float originX, float originY,
                         int x, int y, int w, int h, int left, int top, int right, int bottom) {
            this.pose = pose;
            this.ppu = ppu;
            this.originX = originX;
            this.originY = originY;
            this.rectX = x;
            this.rectY = y;
            this.rectW = w;
            this.rectH = h;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        /** The current pose as a screen-pixel transform, or null when the pose is rotated, flipped or tiny. */
        static @Nullable Geometry begin(GuiGraphics g, int x, int y, int w, int h) {
            Matrix3x2f pose = new Matrix3x2f(g.pose());
            if (Math.abs(pose.m01()) > 1e-3f || Math.abs(pose.m10()) > 1e-3f) return null;
            float scale = pose.m00();
            if (scale <= 1e-3f || Math.abs(pose.m11() - scale) > 1e-3f * scale) return null;
            int gui = Minecraft.getInstance().getWindow().getGuiScale();
            float ppu = scale * gui;
            // tiny windows still get snapped, blended shapes (a whole design unit may be under one pixel there)
            if (ppu < 0.25f || ppu > 64f) return null;
            float ox = pose.m20() * gui;
            float oy = pose.m21() * gui;
            int left = Math.round(x * ppu + ox);
            int top = Math.round(y * ppu + oy);
            int right = Math.round((x + w) * ppu + ox);
            int bottom = Math.round((y + h) * ppu + oy);
            if (right <= left) right = left + 1;
            if (bottom <= top) bottom = top + 1;
            return new Geometry(pose, ppu, ox, oy, x, y, w, h, left, top, right, bottom);
        }

        /** Filled shape; {@code radiusTop}/{@code radiusBottom} are already in screen pixels. */
        void fill(float radiusTop, float radiusBottom, int color) {
            if (radiusTop < 0.25f && radiusBottom < 0.25f) {
                quad(left, top, right, bottom, color);
                return;
            }
            int straightTop = Math.min(bottom, (int) Math.ceil(top + radiusTop));
            int straightBottom = Math.max(straightTop, (int) Math.floor(bottom - radiusBottom));
            if (straightBottom > straightTop) quad(left, straightTop, right, straightBottom, color);
            for (int y = top; y < straightTop; y++) span(y, color, inset(y, top, bottom, radiusTop, radiusBottom));
            for (int y = straightBottom; y < bottom; y++) span(y, color, inset(y, top, bottom, radiusTop, radiusBottom));
        }

        /** One-unit outline: straight middle drawn as two tall bands, curved rows one pixel row at a time. */
        void ring(float radius, int color) {
            int thickness = Math.max(1, Math.round(ppu));
            int holeLeft = left + thickness;
            int holeRight = right - thickness;
            int holeTop = top + thickness;
            int holeBottom = bottom - thickness;
            if (holeRight <= holeLeft || holeBottom <= holeTop) {
                quad(left, top, right, bottom, color);
                return;
            }
            float holeRadius = Math.max(0f, radius - thickness);
            int mergeTop = Math.max((int) Math.ceil(top + radius), (int) Math.ceil(holeTop + holeRadius));
            int mergeBottom = Math.min((int) Math.floor(bottom - radius), (int) Math.floor(holeBottom - holeRadius));
            if (mergeBottom > mergeTop) {
                quad(left, mergeTop, holeLeft, mergeBottom, color);
                quad(holeRight, mergeTop, right, mergeBottom, color);
            }
            for (int y = top; y < bottom; y++) {
                if (y >= mergeTop && y < mergeBottom) continue;
                boolean holeRow = y >= holeTop && y < holeBottom;
                float lx = left + inset(y, top, bottom, radius, radius);
                float rx = right - inset(y, top, bottom, radius, radius);
                if (!holeRow) {
                    span(y, lx, rx, color);
                } else {
                    float in = inset(y, holeTop, holeBottom, holeRadius, holeRadius);
                    span(y, lx, holeLeft + in, color);
                    span(y, holeRight - in, rx, color);
                }
            }
        }

        /** Horizontal inset of a rounded edge at one pixel row (one half of a circle's chord). */
        private static float inset(int y, int top, int bottom, float radiusTop, float radiusBottom) {
            float dy = y + 0.5f;
            if (radiusTop > 0f && dy < top + radiusTop) {
                float d = dy - top;
                return radiusTop - (float) Math.sqrt(Math.max(0f, radiusTop * radiusTop - (radiusTop - d) * (radiusTop - d)));
            }
            if (radiusBottom > 0f && dy > bottom - radiusBottom) {
                float d = bottom - dy;
                return radiusBottom - (float) Math.sqrt(Math.max(0f, radiusBottom * radiusBottom - (radiusBottom - d) * (radiusBottom - d)));
            }
            return 0f;
        }

        private void span(int y, int color, float inset) {
            span(y, left + inset, right - inset, color);
        }

        /** One pixel row, with half-lit pixels where a curved edge cuts through them. */
        private void span(int y, float lx, float rx, int color) {
            if (rx <= lx) return;
            int leftPixel = (int) Math.floor(lx);
            if (leftPixel == (int) Math.floor(rx)) {
                // narrower than one pixel: a single pixel, not two blended halves
                quad(leftPixel, y, leftPixel + 1, y + 1, faded(color, Math.min(1f, rx - lx)));
                return;
            }
            int fullStart = (int) Math.ceil(lx);
            int fullEnd = (int) Math.floor(rx);
            if (fullEnd > fullStart) quad(fullStart, y, fullEnd, y + 1, color);
            float leftPart = lx - (float) Math.floor(lx);
            if (leftPart > 0.004f) {
                int x = (int) Math.floor(lx);
                quad(x, y, x + 1, y + 1, faded(color, 1f - leftPart));
            }
            float rightPart = rx - (float) Math.floor(rx);
            if (rightPart > 0.004f) {
                int x = (int) Math.floor(rx);
                quad(x, y, x + 1, y + 1, faded(color, rightPart));
            }
        }

        private static int faded(int color, float coverage) {
            int alpha = Math.round(((color >>> 24) & 0xFF) * Math.min(1f, Math.max(0f, coverage)));
            return Colors.withAlpha(color, alpha);
        }

        /** One quad with a colour per corner (top-left, bottom-left, bottom-right, top-right). */
        void quadColors(int topLeft, int bottomLeft, int bottomRight, int topRight) {
            vertex(left, top, topLeft);
            vertex(left, bottom, bottomLeft);
            vertex(right, bottom, bottomRight);
            vertex(right, top, topRight);
        }

        /** One quad, in the same vertex order the GUI's own rectangles use (the pipeline draws quads, not triangles). */
        void quad(float x0, float y0, float x1, float y1, int color) {
            vertex(x0, y0, color);
            vertex(x0, y1, color);
            vertex(x1, y1, color);
            vertex(x1, y0, color);
        }

        private void vertex(float screenX, float screenY, int color) {
            int i = vertices++;
            if (i * 2 + 2 > xy.length) {
                xy = java.util.Arrays.copyOf(xy, xy.length * 2);
                colors = java.util.Arrays.copyOf(colors, colors.length * 2);
            }
            xy[i * 2] = (screenX - originX) / ppu;
            xy[i * 2 + 1] = (screenY - originY) / ppu;
            colors[i] = color;
        }

        void submit(GuiGraphics g) {
            if (vertices == 0) return;
            // bounds and the scissor stack are both in GUI space: the rect has to be transformed by the pose,
            // not built from the snapped screen pixels, or a scissor would cull every shape at GUI scale > 1.
            // One unit of margin covers the snapped pixels (and a sub-pixel rect at a tiny scale).
            ScreenRectangle bounds = new ScreenRectangle(rectX - 1, rectY - 1, rectW + 2, rectH + 2).transformMaxBounds(pose);
            ScreenRectangle scissor = g.scissorStack.peek();
            if (scissor != null) bounds = scissor.intersection(bounds);
            if (bounds == null) return;
            g.guiRenderState.submitGuiElement(new Mesh(pose, xy, colors, vertices, scissor, bounds));
        }
    }

    /** Batched position/colour quads drawn by the GUI's plain pipeline. */
    private static final class Mesh implements GuiElementRenderState {
        private final Matrix3x2f pose;
        private final float[] xy;
        private final int[] colors;
        private final int vertices;
        private final @Nullable ScreenRectangle scissorArea;
        private final @Nullable ScreenRectangle bounds;

        private Mesh(Matrix3x2f pose, float[] xy, int[] colors, int vertices,
                     @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) {
            this.pose = pose;
            this.xy = xy;
            this.colors = colors;
            this.vertices = vertices;
            this.scissorArea = scissorArea;
            this.bounds = bounds;
        }

        @Override
        public void buildVertices(VertexConsumer vc) {
            for (int i = 0; i < vertices; i++) {
                vc.addVertexWith2DPose(pose, xy[i * 2], xy[i * 2 + 1]).setColor(colors[i]);
            }
        }

        @Override
        public RenderPipeline pipeline() {
            return RenderPipelines.GUI;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.noTexture();
        }

        @Override
        public @Nullable ScreenRectangle scissorArea() {
            return scissorArea;
        }

        @Override
        public @Nullable ScreenRectangle bounds() {
            return bounds;
        }
    }
}
