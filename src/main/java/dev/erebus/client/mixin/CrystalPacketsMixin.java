package dev.erebus.client.mixin;

import dev.erebus.client.input.TickPhase;
import dev.erebus.client.util.CrystalEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Passes entity removals, the server's time packets and teleports on to {@link CrystalEvents} (and teleports to Auto
 * Clutch, for a pearl's reset of your fall). On the handler's way
 * out, so each runs once, on the game thread (on the network thread the handler hands the packet over by throwing
 * instead). Also clears queued play packets when the server starts a configuration switch, before the client
 * acknowledges it, so old play packets cannot go out under the new protocol state; that reset only touches the
 * synchronized packet gate, so it is safe on either thread. A teleport clears them just before the handler replies to it.
 *
 * <p>Crystal spawns are the one thing read on the network thread, on the handler's way in: {@link TickPhase} needs to
 * know when the packet came in, which is up to a frame before the game thread gets to it.
 */
@Mixin(ClientPacketListener.class)
public abstract class CrystalPacketsMixin {
    @Inject(method = "handleAddEntity", at = @At("HEAD"))
    private void erebus$crystalArrived(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        if (!Minecraft.getInstance().isSameThread()) erebus$stampCrystal(packet);
    }

    /** The server sends an entity's spawn and its data in one bundle, which reaches the game thread as a whole. */
    @Inject(method = "handleBundlePacket", at = @At("HEAD"))
    private void erebus$bundleArrived(ClientboundBundlePacket packet, CallbackInfo ci) {
        if (Minecraft.getInstance().isSameThread()) return;
        for (Packet<?> sub : packet.subPackets()) {
            if (sub instanceof ClientboundAddEntityPacket add) erebus$stampCrystal(add);
        }
    }

    @Unique
    private static void erebus$stampCrystal(ClientboundAddEntityPacket packet) {
        if (packet.getType() == EntityType.END_CRYSTAL) TickPhase.arrived(packet.getId());
    }

    @Inject(method = "handleRemoveEntities", at = @At("RETURN"))
    private void erebus$removeEntities(ClientboundRemoveEntitiesPacket packet, CallbackInfo ci) {
        CrystalEvents.removed(packet.getEntityIds());
    }

    @Inject(method = "handleSetTime", at = @At("RETURN"))
    private void erebus$setTime(ClientboundSetTimePacket packet, CallbackInfo ci) {
        CrystalEvents.time(packet.gameTime());
    }

    /** Signs of life: the server sends these from its own tick only, so it is running even if it keeps no time. */
    @Inject(method = {"handleMoveEntity", "handleEntityPositionSync", "handleBlockChangedAck"}, at = @At("RETURN"))
    private void erebus$heard(CallbackInfo ci) {
        CrystalEvents.heard();
    }

    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void erebus$movePlayer(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        CrystalEvents.teleported();
        dev.erebus.client.module.movement.AutoClutch.teleported();
        dev.erebus.client.module.movement.BlockClutch.teleported(erebus$yawBefore, erebus$pitchBefore);
    }

    /** Your view as the server's position packet finds it. */
    @Unique
    private float erebus$yawBefore, erebus$pitchBefore;

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;isPassenger()Z"))
    private void erebus$beforeMovePlayer(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        var p = net.minecraft.client.Minecraft.getInstance().player;
        if (p == null) return;
        erebus$yawBefore = p.getYRot();
        erebus$pitchBefore = p.getXRot();
    }

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/network/Connection;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private void erebus$beforeTeleportReply(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        // held gameplay describes the place we were just moved from: drop it (keeping protocol replies) before the
        // handler sends the teleport acceptance and the position that confirms it. Done on the way out instead, the
        // reset would also drop that confirming position whenever a hold or delay had queued it.
        dev.erebus.client.input.PacketGate.resetPreservingReplies();
    }

    @Inject(method = "handleRotatePlayer", at = @At("HEAD"))
    private void erebus$rotatePlayer(ClientboundPlayerRotationPacket packet, CallbackInfo ci) {
        // The server just forced our view. Packets queued with the old rotation describe a state it replaced, so
        // drop old gameplay (keeping protocol replies) before the handler sends the new rotation reply.
        dev.erebus.client.input.PacketGate.resetPreservingReplies();
    }

    @Inject(method = "handleRespawn", at = @At("RETURN"))
    private void erebus$respawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        dev.erebus.client.input.PacketGate.resetPreservingReplies();
    }

    @Inject(method = "handleConfigurationStart", at = @At("HEAD"))
    private void erebus$configurationStart(ClientboundStartConfigurationPacket packet, CallbackInfo ci) {
        // the server is leaving play: drop queued play packets before the acknowledgement is sent
        dev.erebus.client.input.PacketGate.reset();
    }
}
