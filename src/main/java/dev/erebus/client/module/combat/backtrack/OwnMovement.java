package dev.erebus.client.module.combat.backtrack;

import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;

import java.util.function.IntPredicate;

/**
 * Which incoming packets change how you move. An anticheat brackets them with latency probes and expects you to move by
 * them only once you answered the probe before: while Backtrack holds probes, moving by a newer packet looks like a
 * move the server never allowed (Grim's Simulation and GroundSpoof), so the held ones are answered first.
 */
public final class OwnMovement {
    /** A fishing rod pulling whoever it hooked. */
    private static final byte ROD_PULL = 31;

    private OwnMovement() {
    }

    /**
     * Whether {@code packet} can change the movement of the player with entity id {@code self}.
     *
     * @param rocket whether an entity id is a firework rocket, whose data says who it pushes
     */
    public static boolean affects(Packet<?> packet, int self, IntPredicate rocket) {
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> sub : bundle.subPackets()) {
                if (affects(sub, self, rocket)) return true;
            }
            return false;
        }
        if (packet instanceof ClientboundSetEntityMotionPacket motion) return motion.id() == self;
        if (packet instanceof ClientboundAddEntityMotionPacket push) return push.id() == self; // an explosion's push
        if (packet instanceof ClientboundSetEntityDataPacket data) return data.id() == self || rocket.test(data.id());
        if (packet instanceof ClientboundUpdateAttributesPacket update) return update.getEntityId() == self;
        if (packet instanceof ClientboundUpdateMobEffectPacket effect) return effect.getEntityId() == self;
        if (packet instanceof ClientboundRemoveMobEffectPacket effect) return effect.entityId() == self;
        if (packet instanceof ClientboundEntityEventPacket event) return event.getEventId() == ROD_PULL;
        return packet instanceof ClientboundExplodePacket
                || packet instanceof ClientboundPlayerPositionPacket
                || packet instanceof ClientboundPlayerAbilitiesPacket
                || packet instanceof ClientboundSetPassengersPacket
                || packet instanceof ClientboundBlockUpdatePacket
                || packet instanceof ClientboundSectionBlocksUpdatePacket
                || packet instanceof ClientboundBlockEventPacket // pistons and shulker boxes push you
                || packet instanceof ClientboundLevelChunkWithLightPacket
                || packet instanceof ClientboundForgetLevelChunkPacket
                || packet instanceof ClientboundRespawnPacket
                || packet instanceof ClientboundLoginPacket
                || packet instanceof ClientboundStartConfigurationPacket;
    }
}
