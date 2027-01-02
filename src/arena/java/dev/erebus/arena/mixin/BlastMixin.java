package dev.erebus.arena.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.erebus.arena.ArenaServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Hands every blast that reaches a player to the arena, with the damage the game worked out for it. */
@Mixin(ServerExplosion.class)
abstract class BlastMixin {
    @Shadow
    @Final
    private Vec3 center;

    @WrapOperation(method = "hurtEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;"
            + "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean arena$blast(Entity hit, ServerLevel level, DamageSource source, float damage,
                                Operation<Boolean> original) {
        if (!(hit instanceof ServerPlayer p)) return original.call(hit, level, source, damage);
        return ArenaServer.blast(p, source, center, damage, () -> original.call(hit, level, source, damage));
    }
}
