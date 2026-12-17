package dev.erebus.client.module.combat.knockbackdelay;

import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;

/**
 * Duck interface added to {@code PacketProcessor$ListenerAndPacket} by its mixin, so the inbound gate can read the
 * task and replay it through the original {@code handle()} later.
 */
public interface InboundPacketTask {
    Packet<?> erebus$packet();

    PacketListener erebus$listener();

    void erebus$replay();
}
