package dev.erebus.client.mixin;

import dev.erebus.client.input.TickPhase;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets {@link TickPhase} hold back a part of a frame's time from the game's tick timer. It is taken off the residual
 * just before the timer adds the whole frame to it, and is always less than the frame: when the method is done the
 * residual, which is also the partial tick everything on screen is drawn with, has still moved forward, only less far.
 * The time between frames that animations and overlays read is left as it is.
 */
@Mixin(DeltaTracker.Timer.class)
public abstract class TickPhaseMixin {
    @Shadow
    private float deltaTickResidual;
    @Shadow
    private long lastMs;

    @Inject(method = "advanceGameTime", at = @At("HEAD"))
    private void erebus$holdBack(long nowMs, CallbackInfoReturnable<Integer> cir) {
        // 50 ms to a tick: time is only ever held back while the level runs at 20 ticks a second
        deltaTickResidual -= (float) (TickPhase.hold(nowMs - lastMs) / 50);
    }
}
