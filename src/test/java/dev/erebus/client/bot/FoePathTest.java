package dev.erebus.client.bot;

import dev.erebus.client.module.combat.crystal.FlightModel;
import dev.erebus.client.module.combat.pearl.PearlAim;
import dev.erebus.client.module.combat.pearl.PearlPhysics;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: where their body is while a pearl flies. We stand over the origin on a floor at 0. */
class FoePathTest {
    private static final AABB US = body(0, 0, 0);

    private static AABB body(double x, double y, double z) {
        return new AABB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
    }

    /** Where a pearl flying level along +z from z = -9 at this height runs into them on that tick, as a z; or -1. */
    private static double met(FoePath path, int tick, double x, double y) {
        double f = path.met(new Vec3(x, y, -9), new Vec3(x, y, 11), tick, 0);
        return f < 0 ? -1 : f * 20 - 9;
    }

    @Test
    void theyGoOnAsTheyWere() {
        FoePath path = new FoePath(body(0, 0, 5), new Vec3(0, 0, 0.5), 3, US);
        assertEquals(5 + 1.5 + 0.5 - 0.3, met(path, 1, 0, 1), 1e-9);
        assertEquals(5 + 1.5 + 2 - 0.3, met(path, 4, 0, 1), 1e-9);
        assertEquals(-1, met(path, 1, 0.4, 1));
        assertEquals(-1, met(path, 1, 0, 2));
    }

    @Test
    void whoWalksAtUsStopsAtUs() {
        FoePath path = new FoePath(body(0, 0, 1), new Vec3(0, 0, -0.3), 5, US);
        assertEquals(0.7 - 0.3, met(path, 3, 0, 1), 1e-9);
    }

    /** The game only looks at the sides a pearl comes in through, so one that starts in a body leaves it. */
    @Test
    void aPearlThatStartsInThemLeavesThem() {
        FoePath path = new FoePath(body(0.2, 0, 0.2), Vec3.ZERO, 0, US);
        for (int tick = 1; tick <= 8; tick++) {
            double margin = PearlPhysics.entityMargin(tick);
            assertEquals(-1, path.met(new Vec3(0, 1.5, 0), new Vec3(0, -3, 0), tick, margin), "tick " + tick);
            // the margin grows with the ticks, and a pearl inside that is inside them all the same
            double edge = -0.1 - margin;
            assertEquals(-1, path.met(new Vec3(edge + 0.01, 1, 0), new Vec3(3, 1, 0), tick, margin), "tick " + tick);
            assertTrue(path.met(new Vec3(edge - 0.01, 1, 0), new Vec3(3, 1, 0), tick, margin) > 0, "tick " + tick);
        }
    }

    @Test
    void atOurFeetAThrowWorksWithThemRightOnUs() {
        PearlAim.Thrower us = new PearlAim.Thrower(new Vec3(0, 1.62, 0), Vec3.ZERO, true);
        for (double near : new double[]{0, 0.1, 0.2, 0.29}) {
            FoePath path = new FoePath(body(near, 0, near), Vec3.ZERO, 3, US);
            PearlAim.Throw t = PearlAim.to(us, Vec3.ZERO, 0, 180, over(path), 40, any -> true);
            assertNotNull(t, near + " away");
            assertTrue(t.lands().y <= 0.3, near + " away");
        }
    }

    /** The game's own numbers from the arena: 0.4 up, and a good half to the side with a Knockback sword. */
    private static final Vec3 KNOCK = new Vec3(0, 0.4, 0.7);

    @Test
    void aHitThatIsntSeenYetPutsThemInTwoPlaces() {
        FoePath path = new FoePath(body(0, 0, 5), Vec3.ZERO, 3, US);
        assertFalse(path.inDoubt());
        // the first move with it is the one a pearl meets on its second tick
        path.knocked(KNOCK, true, 5, FLOOR);
        assertTrue(path.inDoubt());
        assertEquals(-1, met(path, 1, 0, 2), "not yet up");
        assertEquals(4.7, met(path, 2, 0, 1), 1e-9);
        assertEquals(5.4, met(path, 2, 0, 2), 1e-9);
        // still where they were seen, and further on than that
        assertEquals(4.7, met(path, 4, 0, 0.1), 1e-9);
        double second = 5.7 + 0.7 * FlightModel.GROUND_DRAG_H;
        assertEquals(second - 0.3, met(path, 4, 0, 2.4), 1e-9);
    }

    /** The click can come a tick early, and then they are a move behind. */
    @Test
    void aKnockCountsATickEitherWay() {
        FoePath path = new FoePath(body(0, 0, 5), Vec3.ZERO, 3, US);
        path.knocked(new Vec3(0, 0.4, 2), true, 5, FLOOR);
        // 0.4 and 0.71 up after the first and the second move: 2.1 is only met in the first, 2.4 in the second
        double far = 7 + 2 * FlightModel.GROUND_DRAG_H;
        assertEquals(6.7, met(path, 3, 0, 2.1), 1e-9);
        assertEquals(far - 0.3, met(path, 3, 0, 2.4), 1e-9);
    }

    @Test
    void aKnockThatShouldHaveShownByNowIsAsFarAlongAsItShouldBe() {
        FoePath path = new FoePath(body(0, 0, 5), Vec3.ZERO, 2, US);
        path.knocked(KNOCK, true, 0, FLOOR);
        // four moves on the first tick of the flight: 1.09 up
        assertEquals(-1, met(path, 1, 0, 2.9));
        assertTrue(met(path, 1, 0, 2.8) > 6.2);
    }

    @Test
    void theWayDownDoesntFollowThemAfterOurOwnHit() {
        // they stand 0.55 ahead on the floor, out of the way of a flat throw over them, and we look at them 1 up
        PearlAim.Thrower us = new PearlAim.Thrower(new Vec3(0, 2.62, 0), Vec3.ZERO, false);
        FoePath standing = new FoePath(body(0, 0, 0.55), Vec3.ZERO, 2, US.move(0, 1, 0));
        standing.knocked(KNOCK, true, 0, FLOOR);
        PearlAim.Throw t = PearlAim.down(us, 0, 180, 0, over(standing), any -> true);
        assertEquals(180, t.yaw());
        assertTrue(t.lands().y <= 0.3);
    }

    /** Somebody close follows us, or stands, or runs past: seen walking at us, they may be at any of the three. */
    @Test
    void whoMayWalkOtherwiseIsInThreePlaces() {
        FoePath path = new FoePath(body(0, 0, 1.3), new Vec3(0, 0, -0.5), 1, US);
        assertEquals(0.8 - 0.3, met(path, 1, 0, 1), 1e-9);
        path.otherwise(true);
        assertTrue(path.inDoubt());
        assertEquals(1.3 - 1 - 0.3, met(path, 1, 0, 1), 1e-9, "past us");
        // from the other side the first of the three is where they stood
        assertEquals(9 - 1.6, path.met(new Vec3(0, 1, 9), new Vec3(0, 1, -11), 1, 0) * 20, 1e-9);
        path.otherwise(false);
        assertFalse(path.inDoubt());
        assertEquals(0.8 - 0.3, met(path, 1, 0, 1), 1e-9);
    }

    private static final FlightModel.Floor FLOOR = (x, y, z) -> 0;

    /** That path over a floor at 0. */
    private static PearlPhysics.World over(FoePath path) {
        return new PearlPhysics.World() {
            private boolean spoiled;

            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                double met = path.met(new Vec3(fx, fy, fz), new Vec3(tx, ty, tz), tick,
                        PearlPhysics.entityMargin(tick));
                spoiled = met >= 0 && path.inDoubt();
                if (spoiled) return -1;
                return met >= 0 ? met : fy >= 0 && ty < 0 ? fy / (fy - ty) : -1;
            }

            @Override
            public boolean pointless(double x, double y, double z, double vx, double vy, double vz) {
                return spoiled;
            }

            @Override
            public boolean water(double x, double y, double z) {
                return false;
            }
        };
    }
}
