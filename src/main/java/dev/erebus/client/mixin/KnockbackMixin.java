package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.AutoPCrit;
import dev.erebus.client.util.CrystalEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Passes the player's own knockback on to {@link AutoPCrit}, Jump Reset, Knockback, Auto Clutch, Block Clutch and Anti Void,
 * after the client has applied it; explosions that pushed the player on to Auto Clutch, Block Clutch and Anti Void; and
 * the player's damage on to Auto Clutch and Block Clutch, which tell a hit's knockback from the motion the server also
 * sends after fall damage, and to Crystal Aura, which remembers a target whose Thorns hurt the player.
 */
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
            dev.erebus.client.module.combat.LegacyModule.knocked(packet.getMovement());
            dev.erebus.client.module.movement.AutoClutch.motion(packet.getMovement());
            dev.erebus.client.module.movement.BlockClutch.moved();
            dev.erebus.client.module.movement.AntiVoid.knocked();
        }
    }

    @Inject(method = "handleDamageEvent", at = @At("RETURN"))
    private void erebus$damage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || packet.entityId() != mc.player.getId()) return;
        var source = packet.getSource(mc.level);
        dev.erebus.client.module.movement.BlockClutch.hurt(source);
        dev.erebus.client.module.movement.AutoClutch.hurt(source);
        CrystalEvents.damaged(source);
    }

    @Inject(method = "handleExplosion", at = @At("RETURN"))
    private void erebus$explosion(ClientboundExplodePacket packet, CallbackInfo ci) {
        dev.erebus.client.module.movement.AutoClutch.exploded(packet);
        if (packet.playerKnockback().isPresent()) {
            dev.erebus.client.module.movement.BlockClutch.blasted(packet);
            dev.erebus.client.module.movement.AntiVoid.knocked();
        }
    }
}
