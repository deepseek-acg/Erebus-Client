package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.AutoMace;
import dev.erebus.client.module.combat.AutoPearl;
import dev.erebus.client.module.combat.HitFlick;
import dev.erebus.client.module.combat.HitSelect;
import dev.erebus.client.module.combat.LegacyClicker;
import dev.erebus.client.module.combat.SilentAura;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hit Select's hold, and Auto Clicker's on the legacy side: an attack click on an entity that either holds back doesn't
 * reach the game's attack step (nothing is sent; Auto Clicker still swings the arm).
 */
@Mixin(Minecraft.class)
public abstract class HitSelectMixin {
    @Shadow
    public HitResult hitResult;

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void erebus$hitSelect(CallbackInfoReturnable<Boolean> cir) {
        // Hit Select holds the player's own clicks. Auto Mace and Auto Pearl tagged their smash (one click):
        // holding that one here would drop a hit the module counted, and the target in front would go unhit. Trigger
        // Bot and the other modules still ask Hit Select themselves.
        if (AutoMace.takeAttackBypass() | AutoPearl.takeAttackBypass()) return; // both: each flag is for this click
        // Silent Aura's activation click is held back unless its target is already under the crosshair and ready
        if (SilentAura.suppressesManualAttack(hitResult)) {
            cir.setReturnValue(false);
            return;
        }
        if (hitResult instanceof EntityHitResult e
                && (!HitSelect.allows(e.getEntity(), true) || !LegacyClicker.allows(e.getEntity()))) {
            cir.setReturnValue(false);
            return;
        }
        // Hit Flick takes an allowed click on a valid target and sends its own after the flick
        if (HitFlick.interceptClick(hitResult)) cir.setReturnValue(false);
    }
}
