package dev.erebus.client.mixin;

import dev.erebus.client.util.CrystalEvents;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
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
 */
@Mixin(ClientPacketListener.class)
public abstract class CrystalPacketsMixin {
    @Inject(method = "handleRemoveEntities", at = @At("RETURN"))
    private void erebus$removeEntities(ClientboundRemoveEntitiesPacket packet, CallbackInfo ci) {
        CrystalEvents.removed(packet.getEntityIds());
    }

    @Inject(method = "handleSetTime", at = @At("RETURN"))
    private void erebus$setTime(ClientboundSetTimePacket packet, CallbackInfo ci) {
        CrystalEvents.time(packet.gameTime());
    }

    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void erebus$movePlayer(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        CrystalEvents.teleported();
        dev.erebus.client.module.movement.AutoClutch.teleported();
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
