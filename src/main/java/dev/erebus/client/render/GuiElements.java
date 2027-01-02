package dev.erebus.client.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jspecify.annotations.Nullable;

/**
 * Adds the client's own shapes and text to the game's GUI frame. The game keeps the frame's element list and scissor
 * stack private; Fabric API opens both to every mod.
 */
public final class GuiElements {
    private GuiElements() {
    }

    /** Adds one client-drawn element to the frame, alongside the game's own. */
    public static void add(GuiGraphicsExtractor g, GuiElementRenderState element) {
        g.guiRenderState.addGuiElement(element);
    }

    /** The scissor rectangle in effect, or null when nothing is clipped right now. */
    public static @Nullable ScreenRectangle scissor(GuiGraphicsExtractor g) {
        return g.scissorStack.peek();
    }
}
