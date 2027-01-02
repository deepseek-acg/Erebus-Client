package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure: vanilla flight order (move, then gravity and drag, with the horizontal drag picked from the ground state before
 * the move). Heights match research B8.2's table; its horizontal column used the air drag on the take-off tick, which
 * vanilla doesn't (MC LivingEntity.java:2348-2349), so the distances here are vanilla's.
 */
class FlightModelTest {
    static final FlightModel.Floor FLAT = (x, y, z) -> y + 1e-3 >= 0 ? 0 : Double.NEGATIVE_INFINITY;

    @Test
    void sprintKnockUp() {
        double[] h = {0.40, 0.7136, 0.9425, 1.0884, 1.1530, 1.1379};
        double[] x = {0.70, 1.0822, 1.4300, 1.7465, 2.0345, 2.2966};
        FlightModel.State s = new FlightModel.State(0, 0, 0, 0.7, 0.4, 0, true);
        for (int i = 0; i < h.length; i++) {
            s = FlightModel.step(s, FLAT);
            assertEquals(h[i], s.y(), 1e-3, "height at tick " + (i + 1));
            if (i < x.length) assertEquals(x[i], s.x(), 1e-3, "distance at tick " + (i + 1));
            assertFalse(s.onGround());
        }
        int landed = -1;
        s = new FlightModel.State(0, 0, 0, 0.7, 0.4, 0, true);
        for (int t = 1; t <= 20; t++) {
            s = FlightModel.step(s, FLAT);
            if (s.onGround()) {
                landed = t;
                break;
            }
        }
        assertEquals(11, landed);
        // the landing tick starts in the air: air drag on it
        assertEquals(3.2929, s.x(), 1e-3);
        assertEquals(0, s.y(), 1e-9);
        assertEquals(0, s.vy(), 1e-9);
    }

    @Test
    void lowerLift() {
        double[] h = {0.36, 0.64, 0.83, 0.94, 0.97};
        FlightModel.State s = new FlightModel.State(0, 0, 0, 0.4, 0.36, 0, true);
        for (int i = 0; i < h.length; i++) {
            s = FlightModel.step(s, FLAT);
            assertEquals(h[i], s.y(), 0.015, "height at tick " + (i + 1));
        }
    }

    @Test
    void groundFriction() {
        FlightModel.State s = FlightModel.step(new FlightModel.State(0, 0, 0, 1, 0, 0, true), FLAT);
        assertTrue(s.onGround());
        assertEquals(0.546, s.vx(), 1e-9);
        // take-off: starts on the ground, so ground drag although it ends in the air
        FlightModel.State up = FlightModel.step(new FlightModel.State(0, 0, 0, 1, 0.4, 0, true), FLAT);
        assertFalse(up.onGround());
        assertEquals(0.546, up.vx(), 1e-9);
        // landing: starts in the air, so air drag although it ends on the ground
        FlightModel.State down = FlightModel.step(new FlightModel.State(0, 0.1, 0, 1, -0.5, 0, false), FLAT);
        assertTrue(down.onGround());
        assertEquals(0.91, down.vx(), 1e-9);
    }

    @Test
    void advanceRepeatsStep() {
        FlightModel.State a = new FlightModel.State(0, 0, 0, 0.7, 0.4, 0, true);
        FlightModel.State b = a;
        for (int i = 0; i < 5; i++) b = FlightModel.step(b, FLAT);
        assertEquals(b, FlightModel.advance(a, 5, FLAT));
        assertEquals(a, FlightModel.advance(a, 0, FLAT));
    }

    @Test
    void voidFallsForever() {
        FlightModel.State s = FlightModel.advance(new FlightModel.State(0, 0, 0, 0, 0, 0, false), 10, (x, y, z) -> Double.NEGATIVE_INFINITY);
        assertTrue(s.y() < -1);
    }

    @Test
    void steadyWalkMovesItsPushTimesWalkMovePerInput() {
        // walking: speed 0.1 times the keys' 0.98 on friction 0.6 settles at vanilla's 4.317 blocks a second
        FlightModel.State s = new FlightModel.State(0, 0, 0, 0, 0, 0, true);
        for (int i = 0; i < 40; i++) s = FlightModel.step(s, FLAT, 0.098, 0);
        FlightModel.State n = FlightModel.step(s, FLAT, 0.098, 0);
        assertEquals(0.098 * FlightModel.WALK_MOVE_PER_INPUT, n.x() - s.x(), 1e-6);
        assertEquals(4.317 / 20, n.x() - s.x(), 1e-3);
    }

    @Test
    void aStrafeCarriesOnThroughAKnockUp() {
        // the knock replaces the velocity (a plain hit on netherite: 0.24 up and away), the strafe key stays held: a
        // tenth of a block a move sideways, as a strafing victim was seen to drift in testing (0.105-0.115)
        FlightModel.State s = new FlightModel.State(0, 0, 0, 0, 0.24, 0.24, true);
        FlightModel.State prev = s;
        for (int m = 1; m <= 4; m++) {
            FlightModel.State n = FlightModel.step(prev, FLAT, -0.098, 0);
            double dx = n.x() - prev.x();
            assertTrue(dx < -0.07 && dx > -0.11, "move " + m + ": " + dx);
            prev = n;
        }
        assertEquals(FlightModel.advance(s, 4, FLAT).y(), prev.y(), 1e-12); // the keys don't touch the vertical
    }

    /**
     * A 1×1 hole: the floor at y 0, walls one block high on every side of the cell x, z in [0, 1]. Below the walls' top a
     * body's feet stay within 0.3 of the cell's middle; above it, nothing stops it.
     */
    static final FlightModel.Floor HOLE = new FlightModel.Floor() {
        @Override
        public double below(double x, double y, double z) {
            boolean inCell = x - 0.3 >= 0 && x + 0.3 <= 1 && z - 0.3 >= 0 && z + 0.3 <= 1;
            if (!inCell && y + 1e-3 >= 1) return 1; // on a wall's top
            return y + 1e-3 >= 0 ? 0 : Double.NEGATIVE_INFINITY;
        }

        @Override
        public double[] slide(double x, double y, double z, double dx, double dz) {
            if (y >= 1) return new double[]{dx, dz};
            double nx = Math.max(0.3, Math.min(0.7, x + dx)), nz = Math.max(0.3, Math.min(0.7, z + dz));
            return new double[]{nx - x, nz - z};
        }
    };

    @Test
    void aBodyKnockedIntoTheSideOfAHoleStaysInIt() {
        // a hit's knock on netherite: 0.24 up and a third of a block a tick sideways, into the hole's side
        FlightModel.State s = new FlightModel.State(0.5, 0, 0.5, 0.3, 0.24, 0, true);
        for (int i = 0; i < 20; i++) {
            s = FlightModel.step(s, HOLE);
            assertTrue(s.x() <= 0.7 + 1e-9, "left the hole at tick " + i + ": x=" + s.x());
        }
        assertTrue(s.onGround());
        assertEquals(0, s.y(), 1e-9);
        assertEquals(0.7, s.x(), 1e-9); // against the wall, still in the hole
    }

    @Test
    void openGroundHasNoWalls() {
        // the same knock in the open carries on: the default slide is the whole move
        FlightModel.State s = new FlightModel.State(0.5, 0, 0.5, 0.3, 0.24, 0, true);
        for (int i = 0; i < 20; i++) s = FlightModel.step(s, FLAT);
        assertTrue(s.x() > 1.0);
    }

    /** Blocks under x below 1 only: a player-wide footprint (x ± 0.3) stands on them while x is below 1.3. */
    static final FlightModel.Floor LEDGE = (x, y, z) -> x - 0.3 < 1 && y + 1e-3 >= 0 ? 0 : Double.NEGATIVE_INFINITY;

    @Test
    void aSneakingBodyBacksOffTheEdge() {
        // a sneak walk at the ledge (push 0.03): vanilla's Player.maybeBackOffFromEdge cuts the move in 0.05 steps
        // until the footprint keeps ground within the step height, so the body stops on the ledge
        FlightModel.State s = new FlightModel.State(1.0, 0, 0, 0.036, 0, 0, true);
        for (int i = 0; i < 40; i++) {
            s = FlightModel.step(s, LEDGE, 0.03, 0, true);
            assertTrue(s.onGround(), "fell at tick " + i);
            assertTrue(s.x() < 1.3, "left the ledge at tick " + i + ": x=" + s.x());
        }
        assertEquals(0, s.y(), 1e-9);
        assertTrue(s.x() > 1.2, "stops within a back-off step of the edge: x=" + s.x());
        // only the move is cut: the velocity is not, as Entity.move zeroes it only for a collision
        assertTrue(s.vx() > 0.03, "vx=" + s.vx());
    }

    @Test
    void aBodyWalkingWithoutTheGuardFallsOffTheEdge() {
        FlightModel.State s = new FlightModel.State(1.0, 0, 0, 0.036, 0, 0, true);
        for (int i = 0; i < 40; i++) s = FlightModel.step(s, LEDGE, 0.03, 0, false);
        assertFalse(s.onGround());
        assertTrue(s.y() < -1, "y=" + s.y());
    }

    @Test
    void theGuardLetsATakeOffLeave() {
        // vanilla backs off only a move that is not upwards: a jump from the edge flies on
        FlightModel.State s = FlightModel.step(new FlightModel.State(1.25, 0, 0, 0.1, 0.42, 0, true), LEDGE, 0.03, 0,
                true);
        assertEquals(1.25 + 0.13, s.x(), 1e-9);
    }

    @Test
    void aSprintSmashKeepsThemUpUntilTheyCanBeHurtAgainAndAPlainOneDoesNot() {
        // the two throws of someone in netherite, a tick into them
        assertTrue(FlightModel.staysUp(0.4, 0.3136, 9));
        assertFalse(FlightModel.staysUp(0.24, 0.1568, 9));
        assertTrue(FlightModel.staysUp(0.24, 0.1568, 3));
    }

    @Test
    void someoneComingDownIsOnTheGroundBeforeTheHitGetsThere() {
        assertTrue(FlightModel.staysUp(0.2, -0.08, 1));
        assertFalse(FlightModel.staysUp(0.2, -0.08, 3));
    }
}
