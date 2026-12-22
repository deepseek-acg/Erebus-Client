package dev.erebus.client.mixin;

import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import dev.erebus.client.module.misc.Greyscale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@link Greyscale}: runs its pass once the frame is complete, after the HUD, the open screen and the toasts are drawn.
 * The game's own effects (a spectated creeper's view) run before those, over the world only. Not while the game is
 * still loading, when its shaders may not be there yet.
 */
@Mixin(GameRenderer.class)
public abstract class GreyscaleMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private CrossFrameResourcePool resourcePool;

    @Inject(method = "render", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;incrementFrameNumber()V"))
    private void erebus$greyscale(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        if (!Greyscale.on() || !minecraft.isGameLoadFinished()) return;
        PostChain chain = minecraft.getShaderManager().getPostChain(Greyscale.EFFECT, LevelTargetBundle.MAIN_TARGETS);
        if (chain != null) chain.process(minecraft.getMainRenderTarget(), resourcePool);
    }
}
