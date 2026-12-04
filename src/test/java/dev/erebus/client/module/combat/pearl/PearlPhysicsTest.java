package dev.erebus.client.module.combat.pearl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the pearl's launch and flight as ThrowableProjectile / ThrownEnderpearl run them (1.21.11). */
class PearlPhysicsTest {
    /** Open air, no water. */
    static final PearlPhysics.World AIR = new PearlPhysics.World() {
        @Override
        public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
            return -1;
        }

        @Override
        public boolean water(double x, double y, double z) {
            return false;
        }
    };

    /** A flat floor whose top is y = 0. */
    static final PearlPhysics.World FLOOR = new PearlPhysics.World() {
        @Override
        public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
            if (fy >= 0 && ty < 0) return fy / (fy - ty);
            return -1;
        }

        @Override
        public boolean water(double x, double y, double z) {
            return false;
        }
    };

    @Test
    void lookMatchesVanillaAxes() {
        double[] south = PearlPhysics.look(0, 0);
        assertEquals(0, south[0], 1e-6);
        assertEquals(0, south[1], 1e-6);
        assertEquals(1, south[2], 1e-6);
        double[] west = PearlPhysics.look(90, 0); // yaw 90 looks towards -x
        assertEquals(-1, west[0], 1e-4);
        assertEquals(0, west[2], 1e-4);
        double[] up = PearlPhysics.look(0, -90);
        assertEquals(1, up[1], 1e-6);
    }

    @Test
    void launchIsSpeedPlusKnownMovement() {
        double[] v = PearlPhysics.launch(0, 0, 0, 0, 0.1, 0.2, -0.1, false);
        assertEquals(0.1, v[0], 1e-6);
        assertEquals(0.2, v[1], 1e-6); // airborne: the vertical movement is added
        assertEquals(1.5 - 0.1, v[2], 1e-6);
        double[] g = PearlPhysics.launch(0, 0, 0, 0, 0.1, 0.2, -0.1, true);
        assertEquals(0, g[1], 1e-6); // on the ground it isn't
    }

    @Test
    void spreadIsAcrossTheThrow() {
        double[] v = PearlPhysics.launch(30, -20, 1, 0, 0, 0, 0, true);
        double[] l = PearlPhysics.look(30, -20);
        double len = Math.sqrt(l[0] * l[0] + l[1] * l[1] + l[2] * l[2]);
        double along = (v[0] * l[0] + v[1] * l[1] + v[2] * l[2]) / len;
        assertEquals(1.5, along, 1e-6, "sideways spread doesn't change the speed along the throw");
        double across = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2] - along * along);
        assertEquals(1.5 * PearlPhysics.SPREAD, across, 1e-6);
    }

    @Test
    void gravityThenDragEachTick() {
        double[] v = {0, 1, 1};
        PearlPhysics.Flight f = PearlPhysics.fly(0, 10, 0, v, 3, AIR, true);
        assertFalse(f.landed());
        double y = 10, vy = 1, z = 0, vz = 1;
        for (int t = 1; t <= 3; t++) {
            vy = (vy - 0.03) * 0.99;
            vz *= 0.99;
            y += vy;
            z += vz;
            assertEquals(y, f.path()[t * 3 + 1], 1e-9, "y at tick " + t);
            assertEquals(z, f.path()[t * 3 + 2], 1e-9, "z at tick " + t);
        }
    }

    @Test
    void landingIsWhereTheImpactTickBegan() {
        double[] v = PearlPhysics.launch(0, 10, 0, 0, 0, 0, 0, true);
        PearlPhysics.Flight f = PearlPhysics.fly(0, 1.52, 0, v, 60, FLOOR, true);
        assertTrue(f.landed());
        assertTrue(f.landY() >= 0, "the teleport point is free air above the floor");
        int prev = (f.ticks() - 1) * 3;
        assertEquals(f.path()[prev], f.landX(), 1e-9);
        assertEquals(f.path()[prev + 1], f.landY(), 1e-9);
        assertEquals(f.path()[prev + 2], f.landZ(), 1e-9);
        // the last path point is the impact itself, on the floor
        assertEquals(0, f.path()[f.path().length - 2], 1e-9);
    }

    @Test
    void waterDragStartsTheTickAfterEnteringWater() {
        PearlPhysics.World water = new PearlPhysics.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                return -1;
            }

            @Override
            public boolean water(double x, double y, double z) {
                return true;
            }
        };
        PearlPhysics.Flight f = PearlPhysics.fly(0, 0, 0, new double[]{0, 0, 1}, 2, water, true);
        assertEquals(0.99, f.path()[5], 1e-9, "tick 1 drags as air: the new pearl has no water state yet");
        assertEquals(0.99 + 0.99 * 0.8, f.path()[8], 1e-9, "tick 2 drags as water");
    }

    @Test
    void entityMarginGrowsAfterTheFirstTicks() {
        // tickCount is raised before the move: the first move sees 1 ((1 - 2) / 20 < 0, so 0)
        assertEquals(0, PearlPhysics.entityMargin(1), 1e-6);
        assertEquals(0, PearlPhysics.entityMargin(2), 1e-6);
        assertEquals(0.05, PearlPhysics.entityMargin(3), 1e-6);
        assertEquals(0.3, PearlPhysics.entityMargin(8), 1e-6);
        assertEquals(0.3, PearlPhysics.entityMargin(40), 1e-6);
    }

    @Test
    void segmentBox() {
        // straight through a unit box from x = -1
        assertEquals(0.25, PearlPhysics.segmentBox(-1, 0.5, 0.5, 4, 0, 0, 0, 0, 0, 1, 1, 1), 1e-9);
        // starting inside counts as hitting at once
        assertEquals(0, PearlPhysics.segmentBox(0.5, 0.5, 0.5, 1, 0, 0, 0, 0, 0, 1, 1, 1), 1e-9);
        // passing above
        assertEquals(-1, PearlPhysics.segmentBox(-1, 2, 0.5, 4, 0, 0, 0, 0, 0, 1, 1, 1), 1e-9);
        // stopping short
        assertEquals(-1, PearlPhysics.segmentBox(-3, 0.5, 0.5, 2, 0, 0, 0, 0, 0, 1, 1, 1), 1e-9);
    }

    @Test
    void pointlessFlightsAreDropped() {
        PearlPhysics.World giveUp = new PearlPhysics.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                return -1;
            }

            @Override
            public boolean water(double x, double y, double z) {
                return false;
            }

            @Override
            public boolean pointless(double x, double y, double z, double vx, double vy, double vz) {
                return z > 5;
            }
        };
        PearlPhysics.Flight f = PearlPhysics.fly(0, 0, 0, new double[]{0, 0, 1.5}, 60, giveUp, false);
        assertFalse(f.landed());
        assertTrue(f.ticks() < 10);
    }
}
