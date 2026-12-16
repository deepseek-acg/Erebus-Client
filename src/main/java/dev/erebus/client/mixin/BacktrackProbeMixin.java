package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.Backtrack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets Backtrack hold the server's latency probes that arrive behind target positions it is holding, so the probe is
 * answered only after those positions have been applied. The probe handler lives in the shared listener base class;
 * only the play listener ({@link ClientPacketListener}) is affected, never the configuration one.
 *
 * <p>As in {@link BacktrackPacketsMixin}, the thread is checked first, exactly as the vanilla handler does, so the
 * queue is only ever touched on the client thread.
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class BacktrackProbeMixin {
    @Inject(method = "handlePing", at = @At("HEAD"), cancellable = true)
    private void erebus$backtrackProbe(ClientboundPingPacket packet, CallbackInfo ci) {
        if (!((Object) this instanceof ClientPacketListener listener)) return;
        PacketUtils.ensureRunningOnSameThread(packet, listener, Minecraft.getInstance().packetProcessor());
        if (Backtrack.tryHoldProbe(packet, listener)) ci.cancel();
    }
}
