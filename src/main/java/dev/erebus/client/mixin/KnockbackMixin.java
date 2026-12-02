package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.AutoPCrit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passes the player's own knockback on to {@link AutoPCrit}, after the client has applied it. */
@Mixin(ClientPacketListener.class)
public abstract class KnockbackMixin {
    @Inject(method = "handleSetEntityMotion", at = @At("RETURN"))
    private void erebus$motion(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Entity e = mc.level.getEntity(packet.getId());
        if (e == mc.player) {
            AutoPCrit.knockedUp(packet.getMovement());
            dev.erebus.client.module.combat.JumpReset.knocked(packet.getMovement());
        }
    }
}
