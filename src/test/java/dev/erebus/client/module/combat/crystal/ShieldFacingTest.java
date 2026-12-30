package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: a raised shield covers the half in front of its holder. Yaw 0 looks along +z. */
class ShieldFacingTest {
    private static final Vec3 HOLDER = new Vec3(0, 64, 0);

    @Test
    void coversTheFront() {
        assertTrue(Protection.shieldFaces(0, new Vec3(0, 64, 3), HOLDER));
        assertTrue(Protection.shieldFaces(0, new Vec3(3, 66, 0.5), HOLDER));
        assertTrue(Protection.shieldFaces(90, new Vec3(-3, 64, 0), HOLDER));
    }

    @Test
    void leavesTheBackOpen() {
        assertFalse(Protection.shieldFaces(0, new Vec3(0, 64, -3), HOLDER));
        assertFalse(Protection.shieldFaces(0, new Vec3(3, 64, -0.5), HOLDER));
        assertFalse(Protection.shieldFaces(90, new Vec3(3, 64, 0), HOLDER));
    }
}
