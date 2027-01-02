package dev.erebus.client.module.combat.pearl;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    private static PearlAim.Throw to(PearlAim.Thrower from, Vec3 spot, PearlPhysics.World world, int maxTicks) {
        return PearlAim.to(from, spot, 0, 180, world, maxTicks, t -> true);
    }

    private static PearlAim.Throw down(PearlAim.Thrower from, float yaw, double floor, PearlPhysics.World world) {
        return PearlAim.down(from, yaw, yaw, floor, world, t -> true);
    }

    /** The flat floor and a body on it, 0.6 wide and 1.8 high, its middle at (x, z) from height {@code up} on. */
    private static PearlPhysics.World bodyAt(double x, double up, double z) {
        return new PearlPhysics.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                double body = PearlPhysics.segmentBox(fx, fy, fz, tx - fx, ty - fy, tz - fz, x - 0.3, up, z - 0.3,
                        x + 0.3, up + 1.8, z + 0.3);
                return body >= 0 ? body : FLAT.hit(fx, fy, fz, tx, ty, tz, tick);
            }

            @Override
            public boolean water(double x, double y, double z) {
                return false;
            }
        };
    }

    @Test
    void atOurFeetItKeepsTheView() {
        for (float view : new float[]{-170, -30, 0, 77, 400}) {
            PearlAim.Throw t = PearlAim.to(standing(0), Vec3.ZERO, view, view + 180, FLAT, 80, any -> true);
            assertEquals(view, t.yaw());
            assertTrue(low(standing(0), t) >= 0.9);
        }
    }

    @Test
    void atOurFeetItTurnsWhenSomebodyStandsInTheView() {
        PearlPhysics.World them = bodyAt(0, 0, 0.45);
        PearlAim.Throw t = PearlAim.to(standing(0), Vec3.ZERO, 0, 180, them, 80, any -> true);
        assertEquals(180, t.yaw());
        assertTrue(t.lands().y <= 0.3);
    }

    @Test
    void atOurFeetItTurnsWhenTheViewsLandingIsNoGood() {
        PearlAim.Throw t = PearlAim.to(standing(0), Vec3.ZERO, 45, -100, FLAT, 80, any -> any.yaw() != 45);
        assertEquals(-100, t.yaw());
    }

    @Test
    void elsewhereTheViewDoesntMatter() {
        Vec3 spot = new Vec3(0, 0, 1.5);
        assertEquals(PearlAim.to(standing(0), spot, 0, 180, FLAT, 80, any -> true),
                PearlAim.to(standing(0), spot, 90, 180, FLAT, 80, any -> true));
    }

    @Test
    void theWayDownKeepsTheViewUnlessSomebodyIsInIt() {
        assertEquals(20, PearlAim.down(standing(1.1), 20, -160, 0, FLAT, any -> true).yaw());
        // in front of a view along +z, knocked up like us
        PearlAim.Throw t = PearlAim.down(standing(1.1), 0, 180, 0, bodyAt(0, 0.7, 0.45), any -> true);
        assertEquals(180, t.yaw());
        assertTrue(t.lands().y <= 0.3);
        assertNull(PearlAim.down(standing(1.1), 0, 180, 0, FLAT, any -> false));
    }

    @Test
    void straightDownFromTheGround() {
        PearlAim.Throw t = to(standing(0), Vec3.ZERO, FLAT, 80);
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
                PearlAim.Throw t = down(from, 30, 0, FLAT);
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
            PearlAim.Throw t = to(from, Vec3.ZERO, FLAT, 80);
            assertNotNull(t);
            double low = low(from, t);
            assertTrue(low >= 0.9, "moving " + speed + ": " + low);
        }
    }

    @Test
    void theSameQuestionGetsTheSameAnswer() {
        Vec3 spot = new Vec3(3, 0, 9);
        assertEquals(to(standing(0.7), spot, FLAT, 80), to(standing(0.7), spot, FLAT, 80));
    }

    @Test
    void reachesASpot() {
        for (int away : new int[]{3, 4, 6, 8, 12, 20}) {
            PearlAim.Throw t = to(standing(0), new Vec3(0, 0, away), FLAT, 80);
            assertNotNull(t, away + " blocks");
            assertEquals(away, t.lands().z, PearlAim.MISS, away + " blocks");
        }
    }

    @Test
    void knockedUpStraightDownIsNoWayDown() {
        PearlAim.Throw t = down(standing(1.15), 0, 0, FLAT);
        assertNotNull(t);
        assertTrue(t.lands().y <= 0.3, "came out " + t.lands().y + " up"); // straight down: 1.16
        assertEquals(3, t.ticks());
    }

    @Test
    void theWayDownKeepsTheView() {
        PearlAim.Thrower from = new PearlAim.Thrower(EYE.add(0, 1.15, 0), new Vec3(0.28, 0, 0.1), false);
        PearlAim.Throw t = down(from, 137.5f, 0, FLAT);
        assertNotNull(t);
        assertEquals(137.5f, t.yaw());
        assertTrue(t.lands().y <= 0.3, "came out " + t.lands().y + " up");
    }

    @Test
    void ownSpeedIsCountedIn() {
        Vec3 sprint = new Vec3(0, 0, 0.28);
        PearlAim.Throw t = to(new PearlAim.Thrower(EYE, sprint, true), new Vec3(0, 0, 6), FLAT, 80);
        assertNotNull(t);
        assertEquals(6, t.lands().z, PearlAim.MISS);
    }

    @Test
    void theViewIsTurnedAgainstASidewaysSpeed() {
        Vec3 strafe = new Vec3(0.28, 0, 0);
        PearlAim.Throw t = to(new PearlAim.Thrower(EYE, strafe, true), new Vec3(0, 0, 12), FLAT, 80);
        assertNotNull(t);
        assertEquals(0, t.lands().x, PearlAim.MISS);
        assertEquals(12, t.lands().z, PearlAim.MISS);
        assertTrue(t.yaw() > 5, "drifting to +x needs a view towards -x, got yaw " + t.yaw());
    }

    @Test
    void whatItPromisesIsWhatTheFlightDoes() {
        Vec3 known = new Vec3(0.2, 0.3, -0.1);
        PearlAim.Thrower from = new PearlAim.Thrower(new Vec3(2, 3.62, 5), known, false);
        PearlAim.Throw t = to(from, new Vec3(-4, 0, 9), FLAT, 80);
        assertNotNull(t);
        double[] v = PearlPhysics.launch(t.yaw(), t.pitch(), 0, 0, known.x, known.y, known.z, false);
        PearlPhysics.Flight f = PearlPhysics.fly(2, 3.62 - PearlPhysics.EYE_DROP, 5, v, 80, FLAT, false);
        assertEquals(new Vec3(f.landX(), f.landY(), f.landZ()), t.lands());
        assertEquals(f.ticks(), t.ticks());
    }

    @Test
    void aWallInTheWayIsNoThrow() {
        assertNull(to(standing(0), new Vec3(0, 0, 8), wallAt(4, 10), 20));
    }

    @Test
    void tooFewTicksIsNoThrow() {
        assertNull(to(standing(0), new Vec3(0, 0, 20), FLAT, 5));
        assertNull(down(standing(8), 0, 0, FLAT), "8 up is more than 4 ticks from the floor");
    }

    private static final Vec3 TWELVE = new Vec3(0, 0, 12);

    /** Whether a click will do with the view so many degrees higher than planned, over the flat floor. */
    private static boolean willDo(PearlAim.Throw planned, float higher, Predicate<PearlAim.Throw> safe) {
        return PearlAim.real(standing(0), planned.yaw(), planned.pitch() - higher, planned, FLAT, 80, safe) != null;
    }

    /** Lava from so far on. */
    private static Predicate<PearlAim.Throw> lavaFrom(double z) {
        return t -> t.lands().z < z;
    }

    @Test
    void aViewThatLandsInLavaWontDoThoughThePlanIsFine() {
        PearlAim.Throw any = to(standing(0), TWELVE, FLAT, 80);
        Predicate<PearlAim.Throw> safe = lavaFrom(any.lands().z + 2);
        PearlAim.Throw planned = PearlAim.to(standing(0), TWELVE, 0, 180, FLAT, 80, safe);
        assertNotNull(planned);
        assertTrue(willDo(planned, 0, safe));
        // near enough to the plan, so without the lava it is as good
        assertTrue(willDo(planned, 1, t -> true));
        assertFalse(willDo(planned, 1, safe));
    }

    @Test
    void lavaOnlyTheSpreadReachesIsTooNear() {
        PearlAim.Throw planned = to(standing(0), TWELVE, FLAT, 80);
        Predicate<PearlAim.Throw> justBehind = lavaFrom(planned.lands().z + 0.1);
        assertTrue(justBehind.test(planned));
        assertFalse(willDo(planned, 0, justBehind));
        // nor is it planned, or it would be aimed at again and again and never thrown
        PearlAim.Throw other = PearlAim.to(standing(0), TWELVE, 0, 180, FLAT, 80, justBehind);
        assertTrue(other == null || willDo(other, 0, justBehind));
    }

    @Test
    void aFewDegreesMatterOnALongWayOnly() {
        for (Vec3 near : new Vec3[]{Vec3.ZERO, new Vec3(0, 0, 3)}) {
            PearlAim.Throw planned = to(standing(0), near, FLAT, 80);
            for (float off : new float[]{-3.9f, -2, 2, 3.9f}) {
                if (planned.pitch() - off <= 90) assertTrue(willDo(planned, off, t -> true), near + ", " + off);
            }
        }
        PearlAim.Throw far = to(standing(0), new Vec3(0, 0, 18), FLAT, 80);
        assertTrue(willDo(far, 0, t -> true));
        assertFalse(willDo(far, 3.9f, t -> true));
        assertFalse(willDo(far, -3.9f, t -> true));
    }

    /** Who falls gets another plan every tick, and the view is always one behind: waiting wouldn't help. */
    @Test
    void inTheAirTheViewMayBeATickBehind() {
        for (int away : new int[]{12, 18, 24}) {
            Vec3 spot = new Vec3(0, 0, away);
            Vec3 falling = new Vec3(0.1, -0.1, 0), next = new Vec3(0.1, (-0.1 - 0.08) * 0.98, 0);
            PearlAim.Thrower before = new PearlAim.Thrower(EYE.add(0, 1.2, 0), falling, false);
            PearlAim.Thrower now = new PearlAim.Thrower(before.eye().add(next), next, false);
            PearlAim.Throw view = to(before, spot, FLAT, 80), planned = to(now, spot, FLAT, 80);
            PearlAim.Throw real = PearlAim.real(now, view.yaw(), view.pitch(), planned, FLAT, 80, t -> true);
            assertNotNull(real, away + " blocks");
            // it is still looked at where that one lands
            assertNull(PearlAim.real(now, view.yaw(), view.pitch(), planned, FLAT, 80, t -> !near(t, real)));
        }
    }

    private static boolean near(PearlAim.Throw a, PearlAim.Throw b) {
        return a.lands().distanceTo(b.lands()) < 0.1;
    }

    @Test
    void aViewIntoNothingWontDo() {
        PearlAim.Throw planned = to(standing(0), TWELVE, FLAT, 80);
        assertNull(PearlAim.real(standing(0), planned.yaw(), planned.pitch(), planned, FLAT, 3, t -> true));
    }
}
