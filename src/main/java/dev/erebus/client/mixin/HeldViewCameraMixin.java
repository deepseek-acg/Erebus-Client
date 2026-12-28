package dev.erebus.client.mixin;

import dev.erebus.client.input.HeldView;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Draws the camera from {@link HeldView}'s view instead of your player's rotation while a module holds it. Only the
 * rotation the camera starts from changes, so third person still orbits round your player along that view, and
 * Freecam, which sets the camera after this, still wins.
 */
@Mixin(Camera.class)
public abstract class HeldViewCameraMixin {
    @Redirect(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
    private float erebus$heldYaw(Entity entity, float partialTick) {
        return HeldView.engaged() && entity == Minecraft.getInstance().player ? HeldView.yaw() : entity.getViewYRot(partialTick);
    }

    @Redirect(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
    private float erebus$heldPitch(Entity entity, float partialTick) {
        return HeldView.engaged() && entity == Minecraft.getInstance().player ? HeldView.pitch() : entity.getViewXRot(partialTick);
    }
}
