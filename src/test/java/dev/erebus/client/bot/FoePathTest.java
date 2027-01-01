package dev.erebus.client.bot;

import dev.erebus.client.module.combat.pearl.PearlAim;
import dev.erebus.client.module.combat.pearl.PearlPhysics;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    /** That path over a floor at 0. */
    private static PearlPhysics.World over(FoePath path) {
        return new PearlPhysics.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                double met = path.met(new Vec3(fx, fy, fz), new Vec3(tx, ty, tz), tick, PearlPhysics.entityMargin(tick));
                return met >= 0 ? met : fy >= 0 && ty < 0 ? fy / (fy - ty) : -1;
            }

            @Override
            public boolean water(double x, double y, double z) {
                return false;
            }
        };
    }
}
