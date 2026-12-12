package dev.erebus.client.mixin;

import dev.erebus.client.input.HeldViewMove;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Sprint jumps while a view is held: {@code LivingEntity.jumpFromGround} adds its 0.2 boost along the player's yaw,
 * which a module has turned for its aim. The run goes by the held view, so the boost goes along that yaw instead;
 * without this a sprint jump would leap sideways or backwards on the screen.
 */
@Mixin(LivingEntity.class)
public abstract class HeldViewJumpMixin {
    @Redirect(method = "jumpFromGround", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F"))
    private float erebus$jumpWithHeldView(LivingEntity entity) {
        // only the client player: a server-side or mob jump must not read client state, nor go by a held view
        if (!(entity instanceof LocalPlayer local)) return entity.getYRot();
        return HeldViewMove.yawFor(local);
    }
}
