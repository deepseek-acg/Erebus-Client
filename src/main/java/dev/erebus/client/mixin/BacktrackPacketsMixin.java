package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.Backtrack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets Backtrack hold incoming position packets about one target and lets the module clean up when the target or world
 * changes. The target's motion, entity data and rotation-only updates always pass straight through.
 *
 * <p>The HEAD hooks check the thread first, exactly as the vanilla handlers do: on the netty thread
 * {@code PacketUtils.ensureRunningOnSameThread} schedules the packet for the client thread and throws
 * {@code RunningOnDifferentThreadException}, so the queue is only ever touched on the client thread. The RETURN hooks
 * are reached only after that same check, so they also run on the client thread.
 */
@Mixin(ClientPacketListener.class)
public abstract class BacktrackPacketsMixin {
    @Inject(method = "handleMoveEntity", at = @At("HEAD"), cancellable = true)
    private void erebus$backtrackMoveEntity(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
        ClientPacketListener self = (ClientPacketListener) (Object) this;
        PacketUtils.ensureRunningOnSameThread(packet, self, Minecraft.getInstance().packetProcessor());
        if (Backtrack.tryHold(packet, self)) ci.cancel();
    }

    @Inject(method = "handleEntityPositionSync", at = @At("HEAD"), cancellable = true)
    private void erebus$backtrackPositionSync(ClientboundEntityPositionSyncPacket packet, CallbackInfo ci) {
        ClientPacketListener self = (ClientPacketListener) (Object) this;
        PacketUtils.ensureRunningOnSameThread(packet, self, Minecraft.getInstance().packetProcessor());
        if (Backtrack.tryHold(packet, self)) ci.cancel();
    }

    @Inject(method = "handleTeleportEntity", at = @At("HEAD"), cancellable = true)
    private void erebus$backtrackTeleportEntity(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
        ClientPacketListener self = (ClientPacketListener) (Object) this;
        PacketUtils.ensureRunningOnSameThread(packet, self, Minecraft.getInstance().packetProcessor());
        if (Backtrack.tryHold(packet, self)) ci.cancel();
    }

    @Inject(method = "handleEntityPositionSync", at = @At("RETURN"))
    private void erebus$backtrackPositionSyncApplied(ClientboundEntityPositionSyncPacket packet, CallbackInfo ci) {
        Backtrack.onTargetCorrectionApplied(packet.id());
    }

    @Inject(method = "handleTeleportEntity", at = @At("RETURN"))
    private void erebus$backtrackTeleportEntityApplied(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
        Backtrack.onTargetCorrectionApplied(packet.id());
    }

    @Inject(method = "handleRemoveEntities", at = @At("RETURN"))
    private void erebus$backtrackRemoveEntities(ClientboundRemoveEntitiesPacket packet, CallbackInfo ci) {
        Backtrack.onRemoveEntities(packet.getEntityIds());
    }

    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void erebus$backtrackMovePlayer(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        Backtrack.onLocalTeleport();
    }

    @Inject(method = "handleRespawn", at = @At("RETURN"))
    private void erebus$backtrackRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        Backtrack.onRespawn();
    }

    @Inject(method = "handleLogin", at = @At("RETURN"))
    private void erebus$backtrackLogin(ClientboundLoginPacket packet, CallbackInfo ci) {
        Backtrack.onLogin();
    }

    @Inject(method = "handleSetHealth", at = @At("RETURN"))
    private void erebus$backtrackSetHealth(ClientboundSetHealthPacket packet, CallbackInfo ci) {
        Backtrack.onHealth(packet.getHealth());
    }
}
