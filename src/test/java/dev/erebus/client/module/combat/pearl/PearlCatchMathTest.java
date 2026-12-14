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

    /** A pearl thrown from the eyes at (0, {@code eyeY}, 0) and flown {@code ticks} ticks. */
    private static PearlCatchMath.Pearl thrown(float yaw, float pitch, double mx, double my, double mz,
                                               boolean onGround, double eyeY, int ticks) {
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(0, eyeY, 0, yaw, pitch, mx, my, mz, onGround);
        for (int i = 0; i < ticks; i++) p = p.step();
        return p;
    }

    /** A still player's straight-up charge, thrown {@code delay} ticks after a straight-up pearl. */
    private static PearlCatchMath.Plan stillCharge(int delay) {
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, true, 80, delay);
        return PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, true, 0, -90, AIR);
    }

    @Test
    void straightUpPearlIsCaughtAboveTheEye() {
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, true, 80, 3);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0, true, 0, AIR);
        assertNotNull(plan);
        assertTrue(plan.straight(), "the untouched up-line is used: " + plan.pitch());
        assertEquals(0f, plan.yaw(), 1e-6);
        assertTrue(plan.chance() >= PearlCatchMath.SURE, "chance " + plan.chance());
        assertTrue(plan.y() > 95, "caught well above the eyes: " + plan.y());
        assertEquals(plan.tick(), serverCatch(plan, p, 0, 80, 0, 0, 0, 0), "the server's own rule catches it then");
    }

    @Test
    void aDeadStraightChargeCanStillSlipPastTheSlowPearl() {
        // seven ticks late, the charge gains more on the pearl each tick than the pearl moves: its box passes the
        // pearl between two ticks, and the pearl never enters it from outside
        assertNull(stillCharge(7));
        assertEquals(-1, serverCatch(new PearlCatchMath.Plan(0, -90, 0, 0, 0, 0, 1, 0),
                thrown(0, -90, 0, 0, 0, true, 80, 7), 0, 80, 0, 0, 0, 0));
        // while one tick either side it catches
        assertNotNull(stillCharge(6));
        assertNotNull(stillCharge(8));
    }

    @Test
    void anEarlyChargeIsTheSureOne() {
        PearlCatchMath.Plan early = stillCharge(3);
        PearlCatchMath.Plan late = stillCharge(5);
        assertNotNull(early);
        assertNotNull(late);
        assertTrue(early.chance() >= 0.95, "three ticks: " + early.chance());
        assertTrue(late.chance() < PearlCatchMath.SURE, "five ticks is near the edge: " + late.chance());
        assertTrue(late.y() > early.y(), "but it catches higher: " + late.y() + " against " + early.y());
    }

    @Test
    void anUnseenPearlIsScoredWithBothSpreads() {
        assertTrue(PearlCatchMath.spread(false) > PearlCatchMath.spread(true));
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, true, 80, 5);
        PearlCatchMath.Plan known = PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, true, 0, -90,
                PearlCatchMath.spread(true), AIR);
        PearlCatchMath.Plan unknown = PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, true, 0, -90,
                PearlCatchMath.spread(false), AIR);
        assertTrue(unknown.chance() <= known.chance() + 1e-9, unknown.chance() + " against " + known.chance());
    }

    @Test
    void aRunningPearlLeansForwardSoTheChargeCanStillGoStraightUp() {
        // sprinting along +z (yaw 0) at 0.28 a tick: the pearl's drag leaves it behind the straight-up charge
        float lean = PearlCatchMath.leadPitch(80, 0, 0, 0.28, true, 0, 3, AIR);
        assertTrue(lean > -90f && lean < -90f + PearlCatchMath.MAX_LEAD, "a small forward lean: " + lean);
        PearlCatchMath.Pearl leaned = thrown(0, lean, 0, 0, 0.28, true, 80, 3);
        PearlCatchMath.Pearl upright = thrown(0, -90, 0, 0, 0.28, true, 80, 3);
        PearlCatchMath.Plan withLean = PearlCatchMath.check(leaned, 0, 80, 0.84, 0, 0, 0.28, true, 0, -90, AIR);
        PearlCatchMath.Plan without = PearlCatchMath.check(upright, 0, 80, 0.84, 0, 0, 0.28, true, 0, -90, AIR);
        assertNotNull(withLean);
        assertTrue(without == null || withLean.offset() < without.offset(),
                "the pearl enters nearer the charge's middle");
        assertTrue(withLean.chance() >= PearlCatchMath.SURE, "chance " + withLean.chance());
        // standing still or backing off keeps the straight throw
        assertEquals(-90f, PearlCatchMath.leadPitch(80, 0, 0, 0, true, 0, 3, AIR), 1e-6);
        assertEquals(-90f, PearlCatchMath.leadPitch(80, 0, 0, -0.2, true, 0, 3, AIR), 1e-6);
    }

    @Test
    void aStopOnThePearlTakesTheLeanBack() {
        // sprinting at 0.28 when the pearl goes out, then letting go: the pearl keeps the run and the charge doesn't,
        // so no straight-up charge catches it and the charge will have to be aimed. Constant movement still leans the
        // pearl forward, which only carries it further from where the stop leaves you
        SelfMotion.Input sprint = new SelfMotion.Input(1, 0, 1, 0f, 0.13, 0.026, 0.6, false, true, 0.42, 0.08);
        SelfMotion.Collide floor = (x, y, z, dx, dy, dz) -> new double[]{dx, y + dy < 0 ? -y : dy, dz};
        SelfMotion.State running = SelfMotion.after(new SelfMotion.State(0, 0, 0, 0, -0.0784, 0, true, 0, 0, 0),
                sprint, floor, 60);
        SelfMotion.State then = SelfMotion.after(running, sprint.released(), floor, 3);
        double mz = running.mz();
        float kept = PearlCatchMath.leadPitch(80, 0, 0, mz, true, 0, 3, AIR);
        float stopped = PearlCatchMath.leadPitch(80, 0, 0, mz, true, 0, 3, then.x() - running.x(), 80,
                then.z() - running.z(), then.mx(), then.my(), then.mz(), true, AIR);
        assertTrue(kept > -90f, "a run leans the pearl: " + kept);
        assertEquals(-90f, stopped, 1e-6, "a stop doesn't");
    }

    @Test
    void aSlowPearlAfterAStopStillHasACatch() {
        // logged in the game: a stop right after the pearl went out, the pearl 8 blocks up and slowing. Aimed exactly
        // at it, every tick's meeting lets it slip between two ticks of the charge; lines to its later points catch
        PearlCatchMath.Pearl p = new PearlCatchMath.Pearl(-113.574, -50.413, 9.165, -0.0120, 1.2369, 0.2773);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, -113.5, -58.380, 7.787, 0, 0, 0.007, true, 0f, AIR);
        assertNotNull(plan, "a catch exists");
        assertTrue(plan.chance() >= PearlCatchMath.FAIR, "chance " + plan.chance());
    }

    @Test
    void aPearlStepsBackToWhereItWas() {
        PearlCatchMath.Pearl p = thrown(0, -88, 0, 0, 0.2, true, 80, 4);
        PearlCatchMath.Pearl back = p.step().back();
        assertEquals(p.x(), back.x(), 1e-9);
        assertEquals(p.y(), back.y(), 1e-9);
        assertEquals(p.z(), back.z(), 1e-9);
        assertEquals(p.vy(), back.vy(), 1e-9);
        assertEquals(p.vz(), back.vz(), 1e-9);
    }

    @Test
    void aRunningChargeLeansAlongTheViewInsteadOfTurningIt() {
        // sprinting along +z (yaw 0) with an unleaned pearl five ticks out: the drag has left the pearl behind
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0.28, true, 80, 5);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 1.4, 0, 0, 0.28, true, 0, AIR);
        assertNotNull(plan);
        // a turned yaw would turn the run: whatever is thrown keeps the yaw and at most leans forward
        assertEquals(0f, plan.yaw(), 1e-6);
        assertTrue(plan.pitch() >= -90f && plan.pitch() <= -90f + PearlCatchMath.MAX_LEAD, "pitch " + plan.pitch());
        assertTrue(plan.chance() >= PearlCatchMath.FAIR, "chance " + plan.chance());
    }

    @Test
    void aStopBetweenTheThrowsTiltsTheChargeBackOntoThePearl() {
        // the pearl was thrown while moving +x; by the charge's throw the player has stopped
        PearlCatchMath.Pearl p = thrown(0, -90, 0.25, 0, 0, false, 80, 3);
        assertNull(PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, false, 0, -90, AIR),
                "a straight-up charge doesn't reach a pearl that drifted off the line");
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0, false, 0, AIR);
        assertNotNull(plan, "the point-at turn finds the drifting pearl");
        assertFalse(plan.straight());
        assertTrue(plan.chance() > 0.5, "chance " + plan.chance());
        assertTrue(Math.abs(plan.yaw()) > 20, "the charge is turned towards +x: yaw " + plan.yaw());
        assertEquals(plan.tick(), serverCatch(plan, p, 0, 80, 0, 0, 0, 0));
    }

    @Test
    void aStartingMovementIsTakenOutOfTheAim() {
        // the pearl was thrown while still; the charge is thrown while the player moves +x
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, false, 80, 3);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0.25, 0, 0, false, 0, AIR);
        assertNotNull(plan);
        assertFalse(plan.straight(), "the inherited movement is compensated: pitch " + plan.pitch());
        assertTrue(plan.yaw() > 20, "the charge leans against +x, towards -x: yaw " + plan.yaw());
        assertEquals(plan.tick(), serverCatch(plan, p, 0, 80, 0, 0.25, 0, 0));
    }

    @Test
    void aChargeStoppedBelowThePearlDoesNotCatch() {
        // a block at y 83 stops the charge before the pearl at about 84.5
        PearlCatchMath.World ceiling = (fx, fy, fz, tx, ty, tz) -> fy < 83 && ty >= 83 ? (83 - fy) / (ty - fy) : -1;
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, true, 80, 3);
        assertNull(PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, true, 0, -90, ceiling));
    }

    @Test
    void aPearlThatHitsTheFloorIsNotCaught() {
        // one move above the floor: its next move lands, so there is no path to catch it on
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(0, 1.62, 0, 0, 80, 0, 0, 0, true).step();
        assertTrue(p.y() > 0 && p.y() < 0.2, "just above the floor: " + p.y());
        assertNull(PearlCatchMath.solve(p, 0, 1.62, 0, 0, 0, 0, true, 0, FLOOR));
    }

    @Test
    void aPearlSeenARoundTripLateIsFlownOnToWhereTheServerHasIt() {
        PearlCatchMath.Pearl launched = PearlCatchMath.Pearl.launch(0, 80, 0, 37, -80, 0.25, 0, 0.1, false);
        // the server's pearl, six ticks on, with a bit of the throw's spread the launch state can't know
        PearlCatchMath.Pearl server = new PearlCatchMath.Pearl(launched.x() + 0.02, launched.y(), launched.z() - 0.01,
                launched.vx() + 0.02, launched.vy(), launched.vz() - 0.01);
        PearlCatchMath.Pearl[] flight = new PearlCatchMath.Pearl[7];
        flight[0] = server;
        for (int k = 1; k <= 6; k++) flight[k] = flight[k - 1].step();
        // this client shows it two ticks behind: a 100 ms round trip
        PearlCatchMath.Pearl caught = PearlCatchMath.catchUp(flight[4], launched, 6);
        assertEquals(flight[6].x(), caught.x(), 1e-9);
        assertEquals(flight[6].y(), caught.y(), 1e-9);
        assertEquals(flight[6].z(), caught.z(), 1e-9);
        // a pearl already level with the flight is taken as it is
        PearlCatchMath.Pearl level = PearlCatchMath.catchUp(flight[6], launched, 6);
        assertEquals(flight[6].y(), level.y(), 1e-9);
        // the gap is real: two ticks of a rising pearl is more than the charge's whole box
        assertTrue(flight[6].y() - flight[4].y() > 1.2);
    }

    @Test
    void aSlowPearlIsMatchedByItsVelocityAsWellAsItsPosition() {
        PearlCatchMath.Pearl launched = PearlCatchMath.Pearl.launch(0, 80, 0, 0, -90, 0, 0, 0, true);
        // The server's pearl at tick 30, with a plausible +0.02 spread on x and y. Near the top the path's points
        // are close: the nearest point alone is tick 32, two ticks of flight late. The velocity says 30.
        PearlCatchMath.Pearl seen = new PearlCatchMath.Pearl(launched.x(), launched.y(), launched.z(),
                launched.vx() + 0.02, launched.vy() + 0.02, launched.vz());
        for (int k = 0; k < 30; k++) seen = seen.step();
        // This client sees it two ticks behind: by now the server's pearl is at tick 32. The old nearest-position
        // match picked tick 32 and flew it on by nothing, returning the seen pearl.
        PearlCatchMath.Pearl want = seen.step().step();
        PearlCatchMath.Pearl got = PearlCatchMath.catchUp(seen, launched, 32);
        assertEquals(want.x(), got.x(), 1e-9);
        assertEquals(want.y(), got.y(), 1e-9);
        assertEquals(want.z(), got.z(), 1e-9);
        assertEquals(want.vx(), got.vx(), 1e-9);
        assertEquals(want.vy(), got.vy(), 1e-9);
        assertEquals(want.vz(), got.vz(), 1e-9);
    }

    @Test
    void aTinyDriftDoesNotStopThePointAtRescue() {
        // The pearl went out while the player was running +z at 0.16; six ticks later they have slowed to 0.028.
        // The straight or leaned throw has a fair chance (0.671), but the point-at turn is clearly better (0.811).
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(0, 80, 0, 0, -90, 0, 0, 0.16, true);
        for (int k = 0; k < 6; k++) p = p.step();
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0.028, true, 0f, AIR);
        assertNotNull(plan);
        assertFalse(plan.straight(), "the charge is not the straight-up one: pitch " + plan.pitch());
        assertTrue(plan.chance() >= 0.75, "the point-at plan is used: " + plan.chance());
        assertEquals(plan.tick(), serverCatch(plan, p, 0, 80, 0, 0, 0, 0.028),
                "the server's own rule catches it then");
    }

    @Test
    void theViewInHandIsThrownWhenItCatchesAboutAsWellAsTheBestPlan() {
        PearlCatchMath.Pearl p = thrown(0, -90, 0.25, 0, 0, false, 80, 3);
        PearlCatchMath.Plan best = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0, false, 0, AIR);
        assertNotNull(best);
        // the plan's own view replays as the plan
        PearlCatchMath.Plan same = PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, false, best.yaw(), best.pitch(), AIR);
        assertNotNull(same);
        assertEquals(best.chance(), same.chance(), 1e-9);
        assertTrue(PearlCatchMath.goodEnough(same, best));
        // a view well off the line is held back
        PearlCatchMath.Plan off = PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, false,
                best.yaw() + 25f, best.pitch() + 12f, AIR);
        assertFalse(PearlCatchMath.goodEnough(off, best));
        assertFalse(PearlCatchMath.goodEnough(null, best));
    }

    @Test
    void aCoinFlipIsNotThrown() {
        PearlCatchMath.Plan thin = new PearlCatchMath.Plan(0, -90, 10, 0, 0, 0, 0.65, 0);
        assertFalse(PearlCatchMath.goodEnough(thin, thin), "a 0.65 catch is below the floor");
        PearlCatchMath.Plan ok = new PearlCatchMath.Plan(0, -90, 10, 0, 0, 0, 0.71, 0);
        assertTrue(PearlCatchMath.goodEnough(ok, thin), "just above the floor is thrown");
    }

    @Test
    void aTickIsWaitedOnlyForAMuchSurerCatch() {
        PearlCatchMath.Plan sure = new PearlCatchMath.Plan(0, -90, 10, 0, 0, 0, 0.95, 0);
        PearlCatchMath.Plan thin = new PearlCatchMath.Plan(0, -90, 10, 0, 0, 0, 0.4, 0);
        assertTrue(PearlCatchMath.worthWaiting(thin, sure));
        assertTrue(PearlCatchMath.worthWaiting(null, thin));
        assertFalse(PearlCatchMath.worthWaiting(sure, thin));
        assertFalse(PearlCatchMath.worthWaiting(thin, null));
        assertFalse(PearlCatchMath.worthWaiting(thin, new PearlCatchMath.Plan(0, -90, 10, 0, 0, 0, 0.5, 0)));
    }

    @Test
    void aMoveOnlyEntersABoxFromOutside() {
        // up through the bottom face, halfway along
        assertEquals(0.5, PearlCatchMath.enter(-1, 0, -1, 1, 1, 1, 0, -1, 0, 0, 1, 0), 1e-9);
        // starting inside: no hit, which is how a pearl can be passed between two ticks
        assertEquals(-1, PearlCatchMath.enter(-1, 0, -1, 1, 1, 1, 0, 0.5, 0, 0, 2, 0), 1e-9);
        // beside the box
        assertEquals(-1, PearlCatchMath.enter(-1, 0, -1, 1, 1, 1, 2, -1, 0, 2, 1, 0), 1e-9);
        // short of it
        assertEquals(-1, PearlCatchMath.enter(-1, 0, -1, 1, 1, 1, 0, -2, 0, 0, -0.5, 0), 1e-9);
    }

    /**
     * The server's rule, written out on its own: each pearl tick clips its move against the charge's box where the
     * charge stood when the tick began (0.3125 wide, from 0.15 below its position, grown by the pearl's 0.3 margin),
     * and only a move that starts outside the box can enter it. Returns the pearl's tick of the catch, or −1.
     */
    private static int serverCatch(PearlCatchMath.Plan plan, PearlCatchMath.Pearl p, double ex, double ey, double ez,
                                   double mx, double my, double mz) {
        double[] look = PearlPhysics.look(plan.yaw(), plan.pitch());
        double cvx = look[0] * 1.5 + mx, cvy = look[1] * 1.5 + my, cvz = look[2] * 1.5 + mz;
        double cx = ex, cy = ey, cz = ez;
        double px = p.x(), py = p.y(), pz = p.z(), vx = p.vx(), vy = p.vy(), vz = p.vz();
        for (int k = 1; k <= PearlCatchMath.MAX_TICKS; k++) {
            vx *= 0.99;
            vy = (vy - 0.03) * 0.99;
            vz *= 0.99;
            double[] lo = {cx - 0.45625, cy - 0.45, cz - 0.45625};
            double[] hi = {cx + 0.45625, cy - 0.15 + 0.3125 + 0.3, cz + 0.45625};
            double[] from = {px, py, pz};
            double[] d = {vx, vy, vz};
            boolean inside = true;
            for (int a = 0; a < 3; a++) inside &= from[a] > lo[a] && from[a] < hi[a];
            if (!inside && slab(lo, hi, from, d)) return k;
            px += vx;
            py += vy;
            pz += vz;
            cx += cvx;
            cy += cvy;
            cz += cvz;
        }
        return -1;
    }

    /** Whether the segment {@code from → from + d} meets the box (slab test). */
    private static boolean slab(double[] lo, double[] hi, double[] from, double[] d) {
        double t0 = 0, t1 = 1;
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-12) {
                if (from[a] < lo[a] || from[a] > hi[a]) return false;
                continue;
            }
            double ta = (lo[a] - from[a]) / d[a], tb = (hi[a] - from[a]) / d[a];
            t0 = Math.max(t0, Math.min(ta, tb));
            t1 = Math.min(t1, Math.max(ta, tb));
        }
        return t0 <= t1;
    }
}
