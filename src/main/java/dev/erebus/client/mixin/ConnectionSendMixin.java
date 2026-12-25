package dev.erebus.client.mixin;

import dev.erebus.client.input.PacketGate;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets {@link PacketGate} hold, delay and release outgoing game packets for Block Hit's Lag and FakeLag. Every send
 * path funnels through this overload, so one hook is enough; a packet the gate keeps is cancelled
 * here and sent later through the same method, which the gate lets straight out while it is flushing. Flushes from
 * the gate's scheduler thread arrive here too; {@code Connection.send} moves them onto the channel event loop itself.
 */
@Mixin(Connection.class)
public abstract class ConnectionSendMixin {
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V",
            at = @At("HEAD"), cancellable = true)
    private void erebus$packetGate(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        Connection self = (Connection) (Object) this;
        // In a world you host yourself the server's own connections run in this game too. Theirs must never be held,
        // nor be the one your held packets go back out through: that ends the connection.
        if (self.getSending() != PacketFlow.SERVERBOUND) return;
        if (PacketGate.submit(packet, listener, (p, l) -> self.send(p, l, true))) ci.cancel();
    }
}
