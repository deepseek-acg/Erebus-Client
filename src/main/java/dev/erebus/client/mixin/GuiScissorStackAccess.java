package dev.erebus.client.mixin;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The top of the GUI's scissor stack (a private class inside the extractor, so reached by target name). */
@Mixin(targets = "net.minecraft.client.gui.GuiGraphicsExtractor$ScissorStack")
public interface GuiScissorStackAccess {
    @Invoker("peek")
    @Nullable ScreenRectangle erebus$peek();
}
