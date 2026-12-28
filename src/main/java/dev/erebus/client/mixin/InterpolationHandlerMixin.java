package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.backtrack.InterpolationSteps;
import net.minecraft.core.PositionAndRotation;
import net.minecraft.world.entity.AbstractInterpolationHandler;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.PositionPath;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the number of interpolation ticks an entity has left, so Backtrack can copy the game's exact state (position,
 * endpoint and remaining steps) when a hold starts instead of guessing three steps. The count follows the same steps
 * as the handler's own field: as many on a new endpoint, one fewer per tick, zero when it finishes or is cancelled.
 */
@Mixin(AbstractInterpolationHandler.class)
public abstract class InterpolationHandlerMixin implements InterpolationSteps {
    // Not final: setInterpolationLength changes it, and Backtrack's snap does exactly that.
    @Shadow protected int interpolationSteps;
    @Unique private int erebus$remaining;

    @Inject(method = "interpolateTo(Lnet/minecraft/world/entity/PositionPath;FF)V", at = @At("HEAD"))
    private void erebus$trackInterpolateTo(PositionPath newPosition, float newYRot, float newXRot, CallbackInfo ci) {
        InterpolationHandler self = (InterpolationHandler) (Object) this;
        if (interpolationSteps <= 0) {
            erebus$remaining = 0;
            return;
        }
        // The handler keeps the old steps when the same target is set again while already interpolating to it.
        PositionAndRotation target = self.target();
        if (self.hasActiveInterpolation() && target != null
                && target.is(newPosition.endPosition(), newYRot, newXRot)) {
            return;
        }
        erebus$remaining = interpolationSteps;
    }

    @Inject(method = "interpolate", at = @At("HEAD"))
    private void erebus$trackInterpolate(CallbackInfo ci) {
        InterpolationHandler self = (InterpolationHandler) (Object) this;
        if (self.hasActiveInterpolation()) erebus$remaining = Math.max(0, erebus$remaining - 1);
    }

    @Override
    public int erebus$remainingSteps() {
        InterpolationHandler self = (InterpolationHandler) (Object) this;
        if (!self.hasActiveInterpolation()) return 0;
        return Math.max(1, erebus$remaining);
    }
}
