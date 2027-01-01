package dev.erebus.client.module.combat.pearl;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: which view brings a pearl's thrower out at a wanted spot. */
class PearlAimTest {
    static final PearlPhysics.World FLAT = PearlPhysicsTest.FLOOR;
    static final Vec3 EYE = new Vec3(0, 1.62, 0);

    /** Still, with the feet {@code up} blocks over the floor. */
    static PearlAim.Thrower standing(double up) {
        return new PearlAim.Thrower(EYE.add(0, up, 0), Vec3.ZERO, up == 0);
    }

    /** The flat floor with a wall across it at {@code z}, {@code height} blocks high. */
    static PearlPhysics.World wallAt(double z, double height) {
        return new PearlPhysics.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                if (fz < z && tz >= z) {
                    double f = (z - fz) / (tz - fz);
                    if (fy + (ty - fy) * f <= height) return f;
                }
                return FLAT.hit(fx, fy, fz, tx, ty, tz, tick);
            }

            @Override
            public boolean water(double x, double y, double z) {
                return false;
            }
        };
    }

    @Test
    void straightDownFromTheGround() {
        PearlAim.Throw t = PearlAim.to(standing(0), Vec3.ZERO, FLAT, 80);
        assertNotNull(t);
        assertEquals(90, t.pitch(), 1);
        assertEquals(2, t.ticks());
    }

    @Test
    void reachesASpot() {
        for (int away : new int[]{3, 4, 6, 8, 12, 20}) {
            PearlAim.Throw t = PearlAim.to(standing(0), new Vec3(0, 0, away), FLAT, 80);
            assertNotNull(t, away + " blocks");
            assertEquals(away, t.lands().z, PearlAim.MISS, away + " blocks");
        }
    }

    @Test
    void knockedUpStraightDownIsNoWayDown() {
        PearlAim.Throw t = PearlAim.down(standing(1.15), 0, 0, FLAT);
        assertNotNull(t);
        assertTrue(t.lands().y <= 0.3, "came out " + t.lands().y + " up"); // straight down: 1.16
        assertEquals(3, t.ticks());
    }

    @Test
    void theWayDownKeepsTheView() {
        PearlAim.Thrower from = new PearlAim.Thrower(EYE.add(0, 1.15, 0), new Vec3(0.28, 0, 0.1), false);
        PearlAim.Throw t = PearlAim.down(from, 137.5f, 0, FLAT);
        assertNotNull(t);
        assertEquals(137.5f, t.yaw());
        assertTrue(t.lands().y <= 0.3, "came out " + t.lands().y + " up");
    }

    @Test
    void ownSpeedIsCountedIn() {
        Vec3 sprint = new Vec3(0, 0, 0.28);
        PearlAim.Throw t = PearlAim.to(new PearlAim.Thrower(EYE, sprint, true), new Vec3(0, 0, 6), FLAT, 80);
        assertNotNull(t);
        assertEquals(6, t.lands().z, PearlAim.MISS);
    }

    @Test
    void theViewIsTurnedAgainstASidewaysSpeed() {
        Vec3 strafe = new Vec3(0.28, 0, 0);
        PearlAim.Throw t = PearlAim.to(new PearlAim.Thrower(EYE, strafe, true), new Vec3(0, 0, 12), FLAT, 80);
        assertNotNull(t);
        assertEquals(0, t.lands().x, PearlAim.MISS);
        assertEquals(12, t.lands().z, PearlAim.MISS);
        assertTrue(t.yaw() > 5, "drifting to +x needs a view towards -x, got yaw " + t.yaw());
    }

    @Test
    void whatItPromisesIsWhatTheFlightDoes() {
        Vec3 known = new Vec3(0.2, 0.3, -0.1);
        PearlAim.Thrower from = new PearlAim.Thrower(new Vec3(2, 3.62, 5), known, false);
        PearlAim.Throw t = PearlAim.to(from, new Vec3(-4, 0, 9), FLAT, 80);
        assertNotNull(t);
        double[] v = PearlPhysics.launch(t.yaw(), t.pitch(), 0, 0, known.x, known.y, known.z, false);
        PearlPhysics.Flight f = PearlPhysics.fly(2, 3.62 - PearlPhysics.EYE_DROP, 5, v, 80, FLAT, false);
        assertEquals(new Vec3(f.landX(), f.landY(), f.landZ()), t.lands());
        assertEquals(f.ticks(), t.ticks());
    }

    @Test
    void aWallInTheWayIsNoThrow() {
        assertNull(PearlAim.to(standing(0), new Vec3(0, 0, 8), wallAt(4, 10), 20));
    }

    @Test
    void tooFewTicksIsNoThrow() {
        assertNull(PearlAim.to(standing(0), new Vec3(0, 0, 20), FLAT, 5));
        assertNull(PearlAim.down(standing(8), 0, 0, FLAT), "8 up is more than 4 ticks from the floor");
    }
}
