package dev.erebus.client.module.combat.bow;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: the launch delay by how the item fires, and the straight lead that uses it. */
class LaunchTimingTest {
    @Test
    void bowAndTridentFireOnReleaseTwoTicksLate() {
        assertEquals(2, LaunchTiming.delay(true));
    }

    @Test
    void crossbowFiresByUsePacketOneTickLate() {
        assertEquals(1, LaunchTiming.delay(false));
    }

    @Test
    void straightLeadCountsTheDelayOnTopOfTheFlight() {
        Vec3 aim = new Vec3(10, 64, 5);
        Vec3 vel = new Vec3(0.2, 0, -0.1);
        Vec3 at = LaunchTiming.straightAim(aim, vel, 5, LaunchTiming.delay(true));
        assertEquals(10 + 0.2 * 7, at.x, 1e-9);
        assertEquals(5 - 0.1 * 7, at.z, 1e-9);
        assertEquals(10 + 0.2 * 6, LaunchTiming.straightAim(aim, vel, 5, LaunchTiming.delay(false)).x, 1e-9);
    }
}
