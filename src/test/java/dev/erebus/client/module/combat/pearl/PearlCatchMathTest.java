package dev.erebus.client.module.combat.pearl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the straight-up wind-charge catch and the point-at rescue, as the two projectiles fly in 1.21.11. */
class PearlCatchMathTest {
    /** Open air: nothing is hit. */
    static final PearlCatchMath.World AIR = (fx, fy, fz, tx, ty, tz) -> -1;

    /** A flat floor whose top is y = 0. */
    static final PearlCatchMath.World FLOOR = (fx, fy, fz, tx, ty, tz) -> fy >= 0 && ty < 0 ? fy / (fy - ty) : -1;

    /** A pearl thrown from the eyes at (0, {@code eyeY}, 0) and flown three ticks. */
    private static PearlCatchMath.Pearl thrown(float yaw, float pitch, double mx, double my, double mz,
                                               boolean onGround, double eyeY) {
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(0, eyeY, 0, yaw, pitch, mx, my, mz, onGround);
        for (int i = 0; i < 3; i++) p = p.step();
        return p;
    }

    @Test
    void straightUpPearlIsCaughtAboveTheEye() {
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, true, 80);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0, true, 0, AIR);
        assertNotNull(plan);
        assertTrue(plan.straight(), "the untouched up-line is used: " + plan.pitch());
        assertEquals(-90f, plan.pitch(), 1e-6);
        assertEquals(0f, plan.yaw(), 1e-6);
        assertTrue(plan.miss() <= PearlCatchMath.CATCH_RADIUS, "miss " + plan.miss());
        assertTrue(plan.tick() >= 2, "the charge has to travel: tick " + plan.tick());
        assertTrue(plan.y() > 82, "caught above the eyes: " + plan.y());
        assertTrue(replay(plan, p, 0, 80, 0, 0, 0, 0, AIR) <= plan.miss() + 1e-6,
                "the plan's own line really passes that close");
    }

    @Test
    void aSlowWalkIsAimedAtThePearl() {
        // the pearl was thrown while walking; the charge is thrown a few ticks later with the same movement. The
        // straight line has a gap that grows with the catch, so moving takes it out of the trusted case; the aimed
        // throw takes the movement out and is the default while the player moves.
        PearlCatchMath.Pearl p = thrown(37, -90, 0.2, 0, 0.1, false, 80);
        // three ticks of walking since the pearl left the hand: the player has moved too, so this is a steady walk,
        // not a thrown pearl left behind by a still thrower
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0.6, 80, 0.3, 0.2, 0, 0.1, false, 37, AIR);
        assertNotNull(plan);
        assertFalse(plan.straight(), "moving takes the straight line out of the trusted case");
        assertTrue(plan.miss() <= PearlCatchMath.CATCH_RADIUS, "miss " + plan.miss());
        assertTrue(replay(plan, p, 0.6, 80, 0.3, 0.2, 0, 0.1, AIR) <= plan.miss() + 1e-6);
    }

    @Test
    void aStillPlayerKeepsTheStraightLine() {
        PearlCatchMath.Pearl p = thrown(37, -90, 0, 0, 0, true, 80);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0, true, 37, AIR);
        assertNotNull(plan);
        assertTrue(plan.straight(), "still: the unturned line is used");
        assertEquals(37f, plan.yaw(), 1e-6);
        assertTrue(plan.miss() <= PearlCatchMath.CATCH_RADIUS);
    }

    @Test
    void aSteadySprintIsAimed() {
        // the pearl is thrown five ticks before the charge, both while sprinting at 0.25 a tick: the straight line
        // still passes the pearl in the model, but only near the edge of the collision radius, which is what missed
        // in the game. The aimed throw takes the movement out and passes with room to spare.
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(0, 80, 0, 0, -90, 0.25, 0, 0, false);
        for (int i = 0; i < 5; i++) p = p.step();
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 1.25, 80, 0, 0.25, 0, 0, false, 0, AIR);
        assertNotNull(plan);
        assertFalse(plan.straight(), "a line this thin is replaced by the aimed throw: yaw " + plan.yaw()
                + " pitch " + plan.pitch());
        assertTrue(plan.miss() < PearlCatchMath.STRAIGHT_MARGIN, "with room to spare: miss " + plan.miss());
        assertTrue(plan.miss() <= PearlCatchMath.CATCH_RADIUS, "miss " + plan.miss());
        assertTrue(replay(plan, p, 1.25, 80, 0, 0.25, 0, 0, AIR) <= plan.miss() + 1e-6);
    }

    @Test
    void aStopBetweenTheThrowsTiltsTheChargeBackOntoThePearl() {
        // the pearl was thrown while moving +x; by the charge's throw the player has stopped
        PearlCatchMath.Pearl p = thrown(0, -90, 0.25, 0, 0, false, 80);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0, false, 0, AIR);
        assertNotNull(plan, "the point-at turn finds the drifting pearl");
        assertTrue(!plan.straight(), "the straight line is no longer on the pearl");
        assertTrue(plan.miss() <= PearlCatchMath.CATCH_RADIUS, "miss " + plan.miss());
        assertTrue(Math.abs(plan.yaw()) > 20, "the charge is turned towards +x: yaw " + plan.yaw());
        assertTrue(plan.pitch() > -89, "and away from straight up: pitch " + plan.pitch());
        assertTrue(replay(plan, p, 0, 80, 0, 0, 0, 0, AIR) <= plan.miss() + 1e-6,
                "the plan's own line really passes that close");

        // the same charge aimed straight up drifts away from the pearl and misses
        PearlCatchMath.Plan straight = new PearlCatchMath.Plan(0, -90, 1, 0, 0, 0, 0);
        assertTrue(replay(straight, p, 0, 80, 0, 0, 0, 0, AIR) > PearlCatchMath.CATCH_RADIUS,
                "a straight-up charge would not catch a pearl that drifted off the line");
    }

    @Test
    void aStartingMovementIsTakenOutOfTheAim() {
        // the pearl was thrown while still; the charge is thrown while the player moves +x
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, false, 80);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0.25, 0, 0, false, 0, AIR);
        assertNotNull(plan);
        assertTrue(!plan.straight(), "the inherited movement is compensated: pitch " + plan.pitch());
        assertTrue(plan.miss() <= PearlCatchMath.CATCH_RADIUS, "miss " + plan.miss());
        assertTrue(plan.yaw() > 20, "the charge leans against +x, towards -x: yaw " + plan.yaw());
        assertTrue(replay(plan, p, 0, 80, 0, 0.25, 0, 0, AIR) <= plan.miss() + 1e-6);
    }

    @Test
    void aPearlThatHitsTheFloorIsNotCaught() {
        // one move above the floor: its next move lands, so there is no path to catch it on
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(0, 1.62, 0, 0, 80, 0, 0, 0, true).step();
        assertTrue(p.y() > 0 && p.y() < 0.2, "just above the floor: " + p.y());
        assertNull(PearlCatchMath.solve(p, 0, 1.62, 0, 0, 0, 0, true, 0, FLOOR));
    }

    @Test
    void segmentDistanceHandlesCrossingParallelAndDegenerateSegments() {
        assertEquals(0, PearlCatchMath.segmentDistance(-1, 0, 0, 1, 0, 0, 0, -1, 0, 0, 1, 0), 1e-9);
        assertEquals(1, PearlCatchMath.segmentDistance(0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0), 1e-9);
        assertEquals(0, PearlCatchMath.segmentDistance(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), 1e-9);
        assertEquals(0.5, PearlCatchMath.segmentDistance(0, 0, 0, 1, 0, 0, 0, 0.5, 0, 1, 0.5, 0), 1e-9);
    }

    /** Flies the charge from the plan's view and returns the closest it comes to the pearl, tick for tick. */
    private static double replay(PearlCatchMath.Plan plan, PearlCatchMath.Pearl p, double ex, double ey, double ez,
                                 double mx, double my, double mz, PearlCatchMath.World world) {
        double[] look = PearlPhysics.look(plan.yaw(), plan.pitch());
        double cvx = look[0] * 1.5 + mx, cvy = look[1] * 1.5 + my, cvz = look[2] * 1.5 + mz;
        double cx = ex, cy = ey, cz = ez;
        double px = p.x(), py = p.y(), pz = p.z(), pvx = p.vx(), pvy = p.vy(), pvz = p.vz();
        double closest = Double.MAX_VALUE;
        for (int k = 1; k <= PearlCatchMath.MAX_TICKS; k++) {
            double nvx = pvx * 0.99, nvy = (pvy - 0.03) * 0.99, nvz = pvz * 0.99;
            double pnx = px + nvx, pny = py + nvy, pnz = pz + nvz;
            double ph = world.hit(px, py, pz, pnx, pny, pnz);
            double pex = pnx, pey = pny, pez = pnz;
            if (ph >= 0) {
                pex = px + (pnx - px) * ph;
                pey = py + (pny - py) * ph;
                pez = pz + (pnz - pz) * ph;
            }
            double cnx = cx + cvx, cny = cy + cvy, cnz = cz + cvz;
            double ch = world.hit(cx, cy, cz, cnx, cny, cnz);
            double cex = cnx, cey = cny, cez = cnz;
            if (ch >= 0) {
                cex = cx + (cnx - cx) * ch;
                cey = cy + (cny - cy) * ch;
                cez = cz + (cnz - cz) * ch;
            }
            closest = Math.min(closest, PearlCatchMath.segmentDistance(cx, cy, cz, cex, cey, cez,
                    px, py, pz, pex, pey, pez));
            if (ph >= 0 || ch >= 0) break;
            px = pex;
            py = pey;
            pz = pez;
            pvx = nvx;
            pvy = nvy;
            pvz = nvz;
            cx = cex;
            cy = cey;
            cz = cez;
        }
        return closest;
    }
}
