package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.AutoMace;
import dev.erebus.client.module.combat.HitSelect;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hit Select's hold: an attack click on an entity it holds back doesn't reach the game's attack step, as if it hadn't
 * been made (no swing, nothing sent).
 */
@Mixin(Minecraft.class)
public abstract class HitSelectMixin {
    @Shadow
    public HitResult hitResult;

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void erebus$hitSelect(CallbackInfoReturnable<Boolean> cir) {
        // Hit Select holds the player's own clicks. Auto Mace chose its smash already and tagged it (one click only):
        // holding that one here would drop a hit the module counted, and the target in front would go unhit. Trigger
        // Bot and the other modules still ask Hit Select themselves.
        if (AutoMace.takeAttackBypass()) return;
        if (hitResult instanceof EntityHitResult e && !HitSelect.allows(e.getEntity(), true)) {
            cir.setReturnValue(false);
        }
    }
}
