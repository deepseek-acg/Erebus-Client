package dev.erebus.client.module.combat.pearl;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Random;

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
        assertTrue(t.lands().y <= 0.3, "came out " + t.lands().y + " up");
        assertEquals(0, Math.hypot(t.lands().x, t.lands().z), PearlAim.MISS);
        assertEquals(2, t.ticks());
    }

    /** How many of 2000 throws come out low with the game's own spread: a random part on each axis of the world. */
    private static double low(PearlAim.Thrower from, PearlAim.Throw t) {
        Random random = new Random(1);
        int low = 0;
        for (int i = 0; i < 2000; i++) {
            double[] v = PearlPhysics.launch(t.yaw(), t.pitch(), 0, 0, from.known().x, from.known().y, from.known().z,
                    from.onGround());
            for (int axis = 0; axis < 3; axis++) {
                v[axis] += PearlPhysics.SPREAD * (random.nextDouble() - random.nextDouble()) * PearlPhysics.SPEED;
            }
            PearlPhysics.Flight f = PearlPhysics.fly(from.eye().x, from.eye().y - PearlPhysics.EYE_DROP, from.eye().z,
                    v, 80, FLAT, false);
            if (f.landY() <= 0.3) low++;
        }
        return low / 2000.0;
    }

    @Test
    void theSpreadHardlyEverSpoilsAWayDown() {
        for (double up = 0.6; up <= 2.01; up += 0.1) {
            for (double rising : new double[]{-0.2, 0, 0.15, 0.3}) {
                PearlAim.Thrower from = new PearlAim.Thrower(EYE.add(0, up, 0), new Vec3(0.1, rising, 0), false);
                PearlAim.Throw t = PearlAim.down(from, 30, 0, FLAT);
                assertNotNull(t, up + " up, rising " + rising);
                double low = low(from, t);
                assertTrue(low >= 0.9, up + " up, rising " + rising + ": " + low);
            }
        }
    }

    @Test
    void theSpreadHardlyEverSpoilsAThrowAtOurFeet() {
        for (double speed : new double[]{0, 0.1, 0.2, 0.28}) {
            PearlAim.Thrower from = new PearlAim.Thrower(EYE, new Vec3(0, 0, speed), true);
            PearlAim.Throw t = PearlAim.to(from, Vec3.ZERO, FLAT, 80);
            assertNotNull(t);
            double low = low(from, t);
            assertTrue(low >= 0.9, "moving " + speed + ": " + low);
        }
    }

    @Test
    void theSameQuestionGetsTheSameAnswer() {
        Vec3 spot = new Vec3(3, 0, 9);
        assertEquals(PearlAim.to(standing(0.7), spot, FLAT, 80), PearlAim.to(standing(0.7), spot, FLAT, 80));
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
