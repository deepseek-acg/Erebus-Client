package dev.erebus.client.mixin;

import dev.erebus.client.input.HeldViewMove;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Swimming up and down while a view is held: {@code Player.travel} lifts a sprint-swimming player by their look
 * pitch, which is the body's, turned by a module for its aim. The view is what the player is looking along, so the
 * lift follows the view's pitch instead; without this, W and jump in water would dive or climb against the screen.
 */
@Mixin(Player.class)
public abstract class HeldViewSwimMixin {
    @Redirect(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getLookAngle()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 erebus$swimWithHeldView(Player player) {
        if (!(player instanceof LocalPlayer local)) return player.getLookAngle();
        return HeldViewMove.lookFor(local);
    }
}
