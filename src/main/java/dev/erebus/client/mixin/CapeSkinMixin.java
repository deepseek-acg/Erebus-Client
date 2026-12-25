package dev.erebus.client.mixin;

import dev.erebus.client.module.render.Cape;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Puts the Cape module's cape into the skin the game draws for you, on your back and on your elytra. */
@Mixin(AbstractClientPlayer.class)
public abstract class CapeSkinMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void erebus$cape(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin withCape = Cape.skinFor((AbstractClientPlayer) (Object) this, cir.getReturnValue());
        if (withCape != null) cir.setReturnValue(withCape);
    }
}
