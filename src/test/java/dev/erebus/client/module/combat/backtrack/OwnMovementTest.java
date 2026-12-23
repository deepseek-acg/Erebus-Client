package dev.erebus.client.module.combat.backtrack;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which incoming packets change how you move, so the probes Backtrack holds must be answered before them. */
class OwnMovementTest {
    private static final int SELF = 7;
    private static final int ROCKET = 9;
    /** A packet a bundle may carry that has nothing to do with you. */
    private static final ClientboundRemoveEntitiesPacket OTHER =
            new ClientboundRemoveEntitiesPacket(IntArrayList.of(8));

    private static boolean affects(Packet<?> packet) {
        return OwnMovement.affects(packet, SELF, id -> id == ROCKET);
    }

    @Test
    void yourKnockbackCountsAndSomeoneElsesDoesNot() {
        assertTrue(affects(new ClientboundSetEntityMotionPacket(SELF, new Vec3(0.4, 0.4, 0))));
        assertFalse(affects(new ClientboundSetEntityMotionPacket(8, new Vec3(0.4, 0.4, 0))));
    }

    @Test
    void yourKnockbackCountsInsideABundle() {
        assertTrue(affects(new ClientboundBundlePacket(List.of(OTHER,
                new ClientboundSetEntityMotionPacket(SELF, Vec3.ZERO)))));
        assertFalse(affects(new ClientboundBundlePacket(List.of(OTHER))));
    }

    @Test
    void entityDataCountsForYouAndForRockets() {
        // your own data carries gliding and pose; a rocket's says who it pushes
        assertTrue(affects(new ClientboundSetEntityDataPacket(SELF, List.of())));
        assertTrue(affects(new ClientboundSetEntityDataPacket(ROCKET, List.of())));
        assertFalse(affects(new ClientboundSetEntityDataPacket(8, List.of())));
    }

    @Test
    void probesAndOtherEntitiesDoNotCount() {
        assertFalse(affects(new ClientboundPingPacket(1)));
        assertFalse(affects(new ClientboundRemoveEntitiesPacket(IntArrayList.of(8))));
    }
}
