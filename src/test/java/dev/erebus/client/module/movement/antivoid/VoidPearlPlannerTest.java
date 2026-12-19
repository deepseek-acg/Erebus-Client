package dev.erebus.client.module.movement.antivoid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Landing;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Pins the pearl planner on flat platforms: reach, earliest landing, side ties, lateness and the time budget. */
class VoidPearlPlannerTest {
    private static final double EYE = 71.62; // feet at 70: eye 1.62 above
    private static final double HOME_X = 0.5, HOME_Z = 0.5;

    /** Platforms as boxes (minX, minY, minZ, maxX, maxY, maxZ) with standable blocks at their tops. */
    private static final class World implements PearlPhysics.World, VoidFall.Ground {
        final List<double[]> boxes = new ArrayList<>();
        final Set<String> stand = new HashSet<>();

        /** An island whose top is at y = top, from block x0..x1-1 and z0..z1-1. */
        World island(int x0, int x1, int z0, int z1, int top) {
            boxes.add(new double[]{x0, top - 1, z0, x1, top, z1});
            for (int x = x0; x < x1; x++) {
                for (int z = z0; z < z1; z++) stand.add(x + "," + (top - 1) + "," + z);
            }
            return this;
        }

        @Override
        public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
            double best = -1;
            for (double[] b : boxes) {
                double f = PearlPhysics.segmentBox(fx, fy, fz, tx - fx, ty - fy, tz - fz, b[0], b[1], b[2], b[3], b[4], b[5]);
                if (f >= 0 && (best < 0 || f < best)) best = f;
            }
            return best;
        }

        @Override
        public boolean water(double x, double y, double z) {
            return false;
        }

        @Override
        public boolean standable(int x, int y, int z) {
            return stand.contains(x + "," + y + "," + z);
        }
    }

    private static VoidPearlPlanner.Setup setup(int ticksToVoid, int leadTicks, double homeX, double homeZ,
                                                 List<double[]> enemies) {
        return new VoidPearlPlanner.Setup(0.5, EYE, 0.5, 0, 0, 0, ticksToVoid, new double[0], leadTicks, homeX, homeZ,
                enemies, 40);
    }

    private static Landing plan(VoidPearlPlanner.Setup s, World w) {
        VoidPearlPlanner p = new VoidPearlPlanner(s, w, w);
        assertTrue(p.step(Long.MAX_VALUE));
        return p.best();
    }

    @Test
    void findsReachableIsland() {
        World w = new World().island(12, 17, -3, 3, 70);
        Landing l = plan(setup(60, 4, HOME_X, HOME_Z, List.of()), w);
        assertNotNull(l);
        assertEquals(70.0, l.y(), 1e-9);
        assertTrue(l.x() >= 12 && l.x() < 17, "lands on the island, x = " + l.x());
        assertTrue(l.ticks() >= 6 && l.ticks() <= 25, "flight ticks " + l.ticks());
        // the planned view really lands there from the same setup
        Landing again = VoidPearlPlanner.check(setup(60, 4, HOME_X, HOME_Z, List.of()), w, w, l.yaw(), l.pitch());
        assertNotNull(again);
        assertEquals(l.x(), again.x(), 1e-9);
        assertEquals(l.ticks(), again.ticks());
    }

    @Test
    void prefersEarliest() {
        World w = new World().island(8, 12, -3, 3, 70).island(20, 24, -3, 3, 70);
        Landing l = plan(setup(60, 4, HOME_X, HOME_Z, List.of()), w);
        assertNotNull(l);
        assertTrue(l.x() < 13, "the nearer island first, x = " + l.x());
    }

    @Test
    void tieGoesToOwnSide() {
        // mirror islands either side, the same flight ticks: home beside the second one (to the left, x negative)
        World w = new World().island(8, 12, -3, 3, 70).island(-11, -7, -3, 3, 70);
        Landing l = plan(setup(60, 4, -10.5, HOME_Z, List.of()), w);
        assertNotNull(l);
        assertTrue(l.x() < -6, "lands on the island beside home, x = " + l.x());
        // and with home on the other side the choice flips
        Landing other = plan(setup(60, 4, 12.5, HOME_Z, List.of()), w);
        assertNotNull(other);
        assertTrue(other.x() > 6, "x = " + other.x());
    }

    @Test
    void enemiesPushTieAway() {
        World w = new World().island(8, 12, -3, 3, 70).island(-11, -7, -3, 3, 70);
        // two enemies standing on the right island; home in the middle
        List<double[]> enemies = List.of(new double[]{9.5, 70, 0.5}, new double[]{10.5, 70, 0.5});
        Landing l = plan(setup(60, 4, HOME_X, HOME_Z, enemies), w);
        assertNotNull(l);
        assertTrue(l.x() < -6, "the empty island, x = " + l.x());
    }

    @Test
    void lateLandingRejected() {
        World w = new World().island(12, 17, -3, 3, 70);
        // the only island needs about 8 ticks of flight: with a lead of 4 and 6 ticks left it can't be done
        assertNull(plan(setup(6, 4, HOME_X, HOME_Z, List.of()), w));
        // with time to spare the same island is chosen
        assertNotNull(plan(setup(20, 4, HOME_X, HOME_Z, List.of()), w));
        // the pearl range caps the flight too
        VoidPearlPlanner.Setup shortRange = new VoidPearlPlanner.Setup(0.5, EYE, 0.5, 0, 0, 0, 60, new double[0], 4,
                HOME_X, HOME_Z, List.of(), 3);
        assertNull(plan(shortRange, w));
    }

    @Test
    void budgetIsRespected() {
        World w = new World().island(12, 17, -3, 3, 70).island(20, 24, -3, 3, 70);
        VoidPearlPlanner.Setup s = setup(60, 4, HOME_X, HOME_Z, List.of());
        VoidPearlPlanner budgeted = new VoidPearlPlanner(s, w, w);
        assertFalse(budgeted.step(1_000_000L), "1 ms is not enough for the whole search");
        int calls = 1;
        while (!budgeted.step(1_000_000L)) {
            calls++;
            assertTrue(calls < 10_000, "the budgeted search must finish");
        }
        assertTrue(calls > 1);
        VoidPearlPlanner whole = new VoidPearlPlanner(s, w, w);
        assertTrue(whole.step(Long.MAX_VALUE));
        Landing a = budgeted.best(), b = whole.best();
        assertNotNull(a);
        assertNotNull(b);
        assertEquals(b.yaw(), a.yaw());
        assertEquals(b.pitch(), a.pitch());
        assertEquals(b.x(), a.x(), 1e-12);
        assertEquals(b.z(), a.z(), 1e-12);
        assertEquals(b.ticks(), a.ticks());
    }
}
