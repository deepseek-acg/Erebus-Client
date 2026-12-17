package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.Backtrack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips the arm swing the game sends right after an attack that Backtrack cancelled. The attack packet was held back
 * so the ghost hit would not flag on a strict reach check; the swing packet must not go out alone, because a swing at
 * the last attacked target without an attack packet is what Intave's Killaura "missed attack packet" check flags.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerSwingMixin {
    @Inject(method = "swing", at = @At("HEAD"), cancellable = true)
    private void erebus$suppressBacktrackSwing(InteractionHand hand, CallbackInfo ci) {
        if (Backtrack.suppressSwing(hand)) ci.cancel();
    }
}
