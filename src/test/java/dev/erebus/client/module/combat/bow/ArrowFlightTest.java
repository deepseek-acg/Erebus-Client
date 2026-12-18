package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ArrowFlightTest {

    @Test
    void stillShooterHitsTarget() { // 20 blocks along +z, 1 block up
        var s = ArrowFlight.aim(0, 1, 20, 3.0, 0, 0, 0);
        double[] p = ArrowFlight.at(s.yaw(), s.pitch(), 3.0, 0, 0, 0, s.ticks());
        assertEquals(0, p[0], 0.02);
        assertEquals(1, p[1], 0.02);
        assertEquals(20, p[2], 0.02);
        assertTrue(s.pitch() < 0); // aimed above the line
    }

    @Test
    void movingShooterIsCompensated() { // shooter strafing +x at 0.2 b/t, airborne: 0.1 up
        var s = ArrowFlight.aim(0, 0, 25, 3.0, 0.2, 0.1, 0);
        double[] p = ArrowFlight.at(s.yaw(), s.pitch(), 3.0, 0.2, 0.1, 0, s.ticks());
        assertEquals(0, p[0], 0.03);
        assertEquals(0, p[1], 0.03);
        assertEquals(25, p[2], 0.03);
    }

    @Test
    void outOfReachIsNull() {
        assertNull(ArrowFlight.aim(0, 0, 200, 0.6, 0, 0, 0));
    }

    @Test
    void yawFollowsMinecraftConvention() { // yaw 0 = +z, yaw -90 = +x
        var s = ArrowFlight.aim(15, 0, 0, 3.0, 0, 0, 0);
        assertEquals(-90, s.yaw(), 0.5);
    }
}
