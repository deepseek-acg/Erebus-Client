package dev.erebus.client.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.erebus.client.module.render.Freecam;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freecam with Hide hand: no first-person hand floating in front of the free camera. */
@Mixin(GameRenderer.class)
public abstract class FreecamHandMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void erebus$hideHand(CameraRenderState cameraState, PlayerRenderState playerState, GpuTextureView depthTextureView,
                                 CallbackInfo ci) {
        Freecam fc = Freecam.active();
        if (fc != null && fc.hidesHand()) ci.cancel();
    }
}
