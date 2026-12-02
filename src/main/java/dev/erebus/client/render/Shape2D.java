package dev.erebus.client.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.erebus.client.util.Colors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/**
 * Draws rectangles and rounded shapes on whole screen pixels. Straight edges land exactly on the pixel grid;
 * curved edges get one partly covered pixel on each side, so corners read as smooth curves instead of steps.
 * Falls back (returns false) for rotated or non-uniform poses, where pixel snapping has no meaning.
 */
final class Shape2D {
    private Shape2D() {
    }

    /** Filled rounded rectangle in GUI coordinates. {@code roundTop}/{@code roundBottom} pick which corners curve. */
    static boolean roundRect(GuiGraphics g, int x, int y, int w, int h, int r, int color,
                             boolean roundTop, boolean roundBottom) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return false;
        Geometry geo = Geometry.begin(g, x, y, w, h);
        if (geo == null) return false;
        float radius = Math.min(r * geo.ppu, Math.min(geo.right - geo.left, geo.bottom - geo.top) / 2f);
        geo.fill(roundTop ? radius : 0f, roundBottom ? radius : 0f, color);
        geo.submit(g);
        return true;
    }

    /** One-unit rounded outline, drawn only where the border is so translucent interiors are not overpainted. */
    static boolean roundBorder(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        if (w <= 1 || h <= 1 || (color >>> 24) == 0) return false;
        Geometry geo = Geometry.begin(g, x, y, w, h);
        if (geo == null) return false;
        float radius = Math.min(r * geo.ppu, Math.min(geo.right - geo.left, geo.bottom - geo.top) / 2f);
        geo.ring(radius, color);
        geo.submit(g);
        return true;
    }

    /** Horizontal two-colour gradient snapped to whole pixels; the GPU interpolates, so there are no bands. */
    static boolean gradientH(GuiGraphics g, int x, int y, int w, int h, int leftColor, int rightColor) {
        if (w <= 0 || h <= 0) return false;
        Geometry geo = Geometry.begin(g, x, y, w, h);
        if (geo == null) return false;
        geo.quadColors(leftColor, leftColor, rightColor, rightColor);
        geo.submit(g);
        return true;
    }

    /** Plain rectangle snapped to whole pixels. */
    static boolean rect(GuiGraphics g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return false;
        Geometry geo = Geometry.begin(g, x, y, w, h);
        if (geo == null) return false;
        geo.quad(geo.left, geo.top, geo.right, geo.bottom, color);
        geo.submit(g);
        return true;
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
