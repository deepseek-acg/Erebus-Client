package dev.erebus.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The splash is anchored for the old 256-wide logo (width/2 + 123, 69); beside the narrower vertical Erebus lockup it
 * would float alone in the top right. The title screen hides it and draws its own splash at the wordmark instead
 * (see {@code TitleBrand}).
 */
@Mixin(SplashRenderer.class)
public abstract class SplashRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V",
            at = @At("HEAD"), cancellable = true)
    private void erebus$hideOnTitle(GuiGraphicsExtractor g, int width, Font font, float opacity, CallbackInfo ci) {
        if (Minecraft.getInstance().gui.screen() instanceof TitleScreen) ci.cancel();
    }
}
