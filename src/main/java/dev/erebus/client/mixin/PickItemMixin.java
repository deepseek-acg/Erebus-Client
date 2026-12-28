package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.Backtrack;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells Backtrack which item the game picked with this tick, before hotbar keys can change the held slot. Spear Swap
 * picks with a spear and hits with the weapon, and the server's hit check allows the spear's reach for that hit, so
 * Backtrack's safety check has to use the spear's reach too.
 *
 * <p>Since 26.4 the crosshair pick is {@code Minecraft.pick(float)}.
 */
@Mixin(Minecraft.class)
public abstract class PickItemMixin {
    @Inject(method = "pick", at = @At("HEAD"))
    private void erebus$recordPick(float partialTicks, CallbackInfo ci) {
        Backtrack.onPick();
    }
}
