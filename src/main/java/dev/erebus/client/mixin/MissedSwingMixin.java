package dev.erebus.client.mixin;

import dev.erebus.client.util.Attacks;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells {@link Attacks} about your swings at the air: whoever is right in front of you is still being fought. */
@Mixin(Minecraft.class)
public abstract class MissedSwingMixin {
    @Inject(method = "startAttack", at = @At("RETURN"))
    private void erebus$missed(CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = (Minecraft) (Object) this;
        if (mc.player != null && mc.level != null && mc.hitResult != null
                && mc.hitResult.getType() == HitResult.Type.MISS) Attacks.missed(mc.player, mc.level);
    }
}
