package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.Backtrack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skips the arm swing the game sends right after an attack that Backtrack cancelled. The attack packet was held back
 * so the ghost hit would not flag on a strict reach check; the swing packet must not go out alone, because a swing at
 * the last attacked target without an attack packet is what Intave's Killaura "missed attack packet" check flags.
 */
@Mixin(LivingEntity.class)
public abstract class SwingMixin {
    @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/component/SwingAnimation;Z)Z",
            at = @At("HEAD"), cancellable = true)
    private void erebus$suppressBacktrackSwing(InteractionHand hand, SwingAnimation animation, boolean sendToSwingingEntity,
                                               CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this == Minecraft.getInstance().player && Backtrack.suppressSwing(hand)) cir.setReturnValue(false);
    }
}
