package dev.erebus.client.gui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.util.ARGB;

/**
 * Draws an open screen see-through. The game collects everything a screen draws as elements first and turns those into
 * vertices later, so each element collected while a fade is on ({@code ScreenFadeMixin}) is wrapped, and its vertices
 * get that much of their alpha. The screen itself doesn't notice: its slots, the cursor and every click work as always.
 */
public final class ScreenFade {
    private static float opacity = 1;

    private ScreenFade() {
    }

    /** Everything drawn until {@link #end} is drawn at this opacity, 0 to 1. */
    public static void begin(float at) {
        opacity = Math.clamp(at, 0f, 1f);
    }

    public static void end() {
        opacity = 1;
    }

    public static float opacity() {
        return opacity;
    }

    /** The element at {@code opacity}, or the element itself when that changes nothing. */
    public static GuiElementRenderState faded(GuiElementRenderState element, float opacity) {
        return opacity >= 1 ? element : new Faded(element, opacity);
    }

    /**
     * A vertex color at {@code opacity}. Items and the player model are drawn from a texture whose colors have been
     * multiplied by their alpha already, so there the whole color goes down with it, or they would glow instead of
     * fade.
     */
    static int fade(int color, float opacity, boolean premultiplied) {
        int alpha = Math.round(ARGB.alpha(color) * opacity);
        if (!premultiplied) return ARGB.color(alpha, color);
        return ARGB.color(alpha, Math.round(ARGB.red(color) * opacity), Math.round(ARGB.green(color) * opacity),
                Math.round(ARGB.blue(color) * opacity));
    }

    private record Faded(GuiElementRenderState element, float opacity) implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer out) {
            element.buildVertices(new FadedVertices(out, opacity,
                    element.pipeline() == GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA));
        }

        @Override
        public GuiPipeline pipeline() {
            return element.pipeline();
        }

        @Override
        public TextureSetup textureSetup() {
            return element.textureSetup();
        }

        @Override
        public ScreenRectangle scissorArea() {
            return element.scissorArea();
        }

        @Override
        public ScreenRectangle bounds() {
            return element.bounds();
        }
    }

    /** Passes every vertex on, with its color faded. */
    private record FadedVertices(VertexConsumer out, float opacity, boolean premultiplied) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            out.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return setColor(ARGB.color(a, r, g, b));
        }

        @Override
        public VertexConsumer setColor(int color) {
            out.setColor(fade(color, opacity, premultiplied));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            out.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            out.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            out.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            out.setUv3(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            out.setNormal(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            out.setLineWidth(width);
            return this;
        }
    }
}
