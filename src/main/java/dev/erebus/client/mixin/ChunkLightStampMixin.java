package dev.erebus.client.mixin;

import dev.erebus.client.util.ChunkStamps;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Light reaching a chunk, for {@link ChunkStamps}. The light that comes with a chunk and later light updates are both
 * queued and applied a little after their packets, here: Light Finder reads it.
 */
@Mixin(ClientPacketListener.class)
public abstract class ChunkLightStampMixin {
    @Inject(method = "applyLightData", at = @At("TAIL"))
    private void erebus$stamp(int x, int z, ClientboundLightUpdatePacketData data, boolean update, CallbackInfo ci) {
        ChunkStamps.bump(x, z);
    }
}
