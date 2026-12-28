package dev.erebus.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The GUI's element list and its scissor stack. The extractor keeps both private now, and the client's own shapes and
 * font draw as GUI elements that need the current scissor and a way to add themselves.
 */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsAccessor {
    @Accessor("guiRenderState")
    GuiRenderState erebus$guiRenderState();

    @Accessor("scissorStack")
    Object erebus$scissorStack();

    /** Adds one client-drawn element to the frame, alongside the game's own. */
    static void addElement(GuiGraphicsExtractor g, GuiElementRenderState element) {
        ((GuiGraphicsAccessor) g).erebus$guiRenderState().addGuiElement(element);
    }

    /** The scissor rectangle in effect, or null when nothing is clipped right now. */
    static @Nullable ScreenRectangle scissor(GuiGraphicsExtractor g) {
        Object stack = ((GuiGraphicsAccessor) g).erebus$scissorStack();
        return stack == null ? null : ((GuiScissorStackAccess) stack).erebus$peek();
    }
}
