package dev.erebus.arena.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.erebus.arena.ArenaServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Tells the arena of every pearl that brings its thrower somewhere, after the teleport and before its damage. */
@Mixin(ThrownEnderpearl.class)
abstract class PearlMixin {
    @WrapOperation(method = "onHit", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;"
            + "teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)"
            + "Lnet/minecraft/server/level/ServerPlayer;"))
    private ServerPlayer arena$landed(ServerPlayer thrower, TeleportTransition to, Operation<ServerPlayer> original,
                                        @Local(argsOnly = true) HitResult hit) {
        ServerPlayer there = original.call(thrower, to);
        if (there != null) ArenaServer.landed(there, (ThrownEnderpearl) (Object) this, hit);
        return there;
    }
}
