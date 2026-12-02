package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.WTap;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passes every entity attack on to {@link WTap}, before the game sends its attack packet. */
@Mixin(MultiPlayerGameMode.class)
public abstract class AttackMixin {
    @Inject(method = "attack", at = @At("HEAD"))
    private void erebus$attack(Player player, Entity target, CallbackInfo ci) {
        WTap.attacked(player, target);
        if (player == net.minecraft.client.Minecraft.getInstance().player) dev.erebus.client.module.combat.HitSelect.attacked(target);
    }
}
