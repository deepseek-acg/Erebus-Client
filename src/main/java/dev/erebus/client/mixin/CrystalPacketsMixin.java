package dev.erebus.client.mixin;

import dev.erebus.client.util.CrystalEvents;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Passes entity removals, the server's time packets and teleports on to {@link CrystalEvents} (and teleports to Auto
 * Clutch, for a pearl's reset of your fall). On the handler's way
 * out, so each runs once, on the game thread (on the network thread the handler hands the packet over by throwing
 * instead).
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
}
