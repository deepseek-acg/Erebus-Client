package dev.erebus.client.mixin;

import dev.erebus.client.gui.title.TitleBrand;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Puts Erebus's backdrop under the screen's own drawing, and its title lockup and entrance over everything the
 * screen draws (buttons, version line, footer).
 */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin {
    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/Screen;render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V",
                    shift = At.Shift.BEFORE))
    private void erebus$backdrop(GuiGraphics g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        TitleBrand.backdrop(g);
    }

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("TAIL"))
    private void erebus$brand(GuiGraphics g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        TitleBrand.render(g);
    }
}
