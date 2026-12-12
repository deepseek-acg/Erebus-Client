package dev.erebus.client.mixin;

import dev.erebus.client.input.HeldViewMove;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Movement keys while a view is held: {@code Entity.moveRelative} turns the keys by the player's yaw, which a module
 * has turned for its aim. The held view is where the player is looking, so the turn is made by the view's yaw instead
 * ({@link HeldViewMove}); W then walks where the camera looks instead of with the body.
 */
@Mixin(Entity.class)
public abstract class HeldViewMoveMixin {
    @Redirect(method = "moveRelative", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getYRot()F"))
    private float erebus$moveWithHeldView(Entity entity) {
        // only the client player: a server-side or mob move must not read client state, nor go by a held view
        if (!(entity instanceof LocalPlayer local)) return entity.getYRot();
        return HeldViewMove.yawFor(local);
    }
}
