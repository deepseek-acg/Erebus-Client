package dev.erebus.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides Minecraft's logo on the title screen: Erebus draws its own mark and wordmark there instead. The buttons and
 * version line stay; the splash is hidden separately (see {@link SplashRendererMixin}). Other screens that use a logo
 * keep the vanilla one.
 */
@Mixin(LogoRenderer.class)
public abstract class LogoRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IF)V", at = @At("HEAD"), cancellable = true)
    private void erebus$hideVanillaLogo(GuiGraphicsExtractor g, int width, float alpha, CallbackInfo ci) {
        if (Minecraft.getInstance().gui.screen() instanceof TitleScreen) ci.cancel();
    }
}
