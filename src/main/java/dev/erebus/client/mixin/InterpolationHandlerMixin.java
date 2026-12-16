package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.backtrack.InterpolationSteps;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the number of interpolation ticks an entity has left, so Backtrack can copy the game's exact state (position,
 * endpoint and remaining steps) when a hold starts instead of guessing three steps. The count follows the same steps
 * as the handler's own field: three on a new endpoint, one fewer per tick, zero on cancel or when it finishes.
 */
@Mixin(InterpolationHandler.class)
public abstract class InterpolationHandlerMixin implements InterpolationSteps {
    // Not final: setInterpolationLength changes it, and Backtrack's snap does exactly that.
    @Shadow private int interpolationSteps;
    @Unique private int erebus$remaining;

    @Shadow public abstract boolean hasActiveInterpolation();
    @Shadow public abstract Vec3 position();
    @Shadow public abstract float yRot();
    @Shadow public abstract float xRot();

    @Inject(method = "interpolateTo", at = @At("HEAD"))
    private void erebus$trackInterpolateTo(Vec3 newPosition, float newYRot, float newXRot, CallbackInfo ci) {
        if (interpolationSteps <= 0) {
            erebus$remaining = 0;
            return;
        }
        // The handler keeps the old steps when the same target is set again while already interpolating to it.
        if (hasActiveInterpolation()
                && Float.valueOf(yRot()).equals(newYRot)
                && Float.valueOf(xRot()).equals(newXRot)
                && position().equals(newPosition)) {
            return;
        }
        erebus$remaining = interpolationSteps;
    }

    @Inject(method = "interpolate", at = @At("HEAD"))
    private void erebus$trackInterpolate(CallbackInfo ci) {
        if (hasActiveInterpolation()) erebus$remaining = Math.max(0, erebus$remaining - 1);
    }

    @Inject(method = "cancel", at = @At("HEAD"))
    private void erebus$trackCancel(CallbackInfo ci) {
        erebus$remaining = 0;
    }

    @Override
    public int erebus$remainingSteps() {
        if (!hasActiveInterpolation()) return 0;
        return Math.max(1, erebus$remaining);
    }
}
