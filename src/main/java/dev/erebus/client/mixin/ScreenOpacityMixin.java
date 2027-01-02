package dev.erebus.client.mixin;

import dev.erebus.client.gui.ScreenFade;
import dev.erebus.client.module.combat.AutoTotem;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** {@link AutoTotem}'s Inventory opacity: fades the whole screen, its background and tooltips included. */
@Mixin(Screen.class)
public abstract class ScreenOpacityMixin {
    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"))
    private void erebus$fade(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        ScreenFade.begin(AutoTotem.opacityOf((Screen) (Object) this));
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("RETURN"))
    private void erebus$fadeOver(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        ScreenFade.end();
    }
}
