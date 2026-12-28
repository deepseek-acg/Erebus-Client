package dev.erebus.client.mixin;

import dev.erebus.client.module.blatant.NoFall;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets NoFall report the player as on the ground in the movement packet without changing the client's own state.
 * {@code LocalPlayer.sendPosition} reads {@code onGround()} several times to choose and fill the packet, so the flag
 * is set just before it and put back just after: the server sees a landing on every falling tick, the client keeps
 * falling as usual. Only done while the player is really airborne and NoFall says so, so a genuine landing is sent as
 * it is. No packet is written or sent here: this only changes the on-ground flag of the movement packet vanilla was
 * already sending, so the client stays within its rule of never crafting or sending packets of its own.
 */
@Mixin(LocalPlayer.class)
public abstract class NoFallMixin {
    @Unique
    private boolean erebus$groundSpoofed;

    @Inject(method = "sendPosition", at = @At("HEAD"))
    private void erebus$noFallBeforeSend(CallbackInfo ci) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        erebus$groundSpoofed = false;
        if (NoFall.spoofs(self)) {
            self.setOnGround(true);
            erebus$groundSpoofed = true;
        }
    }

    @Inject(method = "sendPosition", at = @At("RETURN"))
    private void erebus$noFallAfterSend(CallbackInfo ci) {
        if (!erebus$groundSpoofed) return;
        erebus$groundSpoofed = false;
        ((LocalPlayer) (Object) this).setOnGround(false);
    }
}
