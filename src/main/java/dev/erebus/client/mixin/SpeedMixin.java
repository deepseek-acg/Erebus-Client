package dev.erebus.client.mixin;

import dev.erebus.client.module.blatant.Speed;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Gives Speed the player's own step just before it is taken, so the speed set is the speed moved. */
@Mixin(LocalPlayer.class)
public abstract class SpeedMixin {
    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 erebus$speed(Vec3 step, MoverType type) {
        return type == MoverType.SELF ? Speed.step((LocalPlayer) (Object) this, step) : step;
    }
}
