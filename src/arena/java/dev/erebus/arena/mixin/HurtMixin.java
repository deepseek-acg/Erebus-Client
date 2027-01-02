package dev.erebus.arena.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.erebus.arena.ArenaServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Measures what a hit really took off a player: health and absorption before it and after. Fabric's damage event tells
 * the damage before armor, and nothing at all about the hit that kills.
 */
@Mixin(LivingEntity.class)
abstract class HurtMixin {
    @WrapOperation(method = "hurtServer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;actuallyHurt(Lnet/minecraft/server/level/ServerLevel;"
                    + "Lnet/minecraft/world/damagesource/DamageSource;F)V"))
    private void arena$measure(LivingEntity self, ServerLevel level, DamageSource source, float damage,
                               Operation<Void> original) {
        float before = self.getHealth() + self.getAbsorptionAmount();
        original.call(self, level, source, damage);
        if (self instanceof ServerPlayer p) {
            ArenaServer.lost(p, source, before - p.getHealth() - p.getAbsorptionAmount());
        }
    }
}
