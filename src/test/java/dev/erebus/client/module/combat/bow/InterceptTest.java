package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.combat.bow.Futures.Path;
import dev.erebus.client.module.combat.bow.Intercept.Result;
import java.util.List;
import org.junit.jupiter.api.Test;

class InterceptTest {
    private static final int N = 80;
    private static final double SPEED = 3.0;

    /** A path from (x0, 0, z) moving dx per tick. */
    private static Path path(String kind, double weight, double x0, double dx, double z) {
        double[] x = new double[N], y = new double[N], zs = new double[N];
        for (int i = 0; i < N; i++) {
            x[i] = x0 + dx * i;
            zs[i] = z;
        }
        return new Path(kind, weight, x, y, zs, false);
    }

    private static Result solve(List<Path> paths, int lead, Intercept.Blocked blocked) {
        return Intercept.solve(paths, 0, 1.52, 0, SPEED, 0, 0, 0, lead, blocked, null);
    }

    private static final Intercept.Blocked OPEN = (a, b) -> false;

    @Test
    void stillTargetIsHit() {
        Path p = path("keep", 1, 0, 0, 20);
        Result r = solve(List.of(p), 0, OPEN);
        assertNotNull(r);
        assertEquals(1.0, r.chance(), 1e-9);
        boolean inside = false;
        for (double t = 0; t <= r.ticks() + 2 && !inside; t += 0.05) {
            double[] a = ArrowFlight.at(r.yaw(), r.pitch(), SPEED, 0, 0, 0, t);
            double x = a[0], y = 1.52 + a[1], z = a[2];
            inside = Math.abs(x) <= 0.6 && z >= 19.4 && z <= 20.6 && y >= -0.3 && y <= 2.1;
        }
        assertTrue(inside, "arrow passes through the inflated box");
    }

    @Test
    void twoCloseFuturesBothHit() {
        Result r = solve(List.of(path("a", 0.5, -0.3, 0, 20), path("b", 0.5, 0.3, 0, 20)), 0, OPEN);
        assertNotNull(r);
        assertEquals(1.0, r.chance(), 1e-9);
    }

    @Test
    void farApartPicksLikelier() {
        Path likely = path("a", 0.7, -2, 0, 20);
        Result r = solve(List.of(likely, path("b", 0.3, 2, 0, 20)), 0, OPEN);
        assertNotNull(r);
        assertEquals(0.7, r.chance(), 1e-9);
        assertSame(likely, r.best());
    }

    @Test
    void blockedAimPointIsSkipped() {
        Path likely = path("a", 0.7, -2, 0, 20);
        Path other = path("b", 0.3, 2, 0, 20);
        Result r = solve(List.of(likely, other), 0, (from, to) -> to[0] < 0);
        assertNotNull(r);
        assertSame(other, r.best());
        assertEquals(0.3, r.chance(), 1e-9);
    }

    @Test
    void leadAddsLatency() {
        List<Path> paths = List.of(path("a", 1, 0, 0.2, 20));
        Result none = solve(paths, 0, OPEN);
        Result lead = solve(paths, 4, OPEN);
        assertNotNull(none);
        assertNotNull(lead);
        assertEquals(none.aimX() + 0.8, lead.aimX(), 0.15);
    }

    @Test
    void launchDelayMovesTheAimByTwoTicksOfWalking() {
        List<Path> paths = List.of(path("a", 1, 0, 0.2, 20));
        Result now = solve(paths, BowAim.lead(0, 0, 0), OPEN);
        Result late = solve(paths, BowAim.lead(0, 0, 2), OPEN);
        assertNotNull(now);
        assertNotNull(late);
        assertEquals(now.aimX() + 2 * 0.2, late.aimX(), 0.05);
    }

    @Test
    void likeliestPathIsKeptClearOfTheEdge() {
        Path main = path("a", 0.6, 0, 0, 15);
        Result r = solve(List.of(main, path("b", 0.2, 0.9, 0, 15), path("c", 0.2, 0.9, 0, 15)), 0, OPEN);
        assertNotNull(r);
        boolean inside = false;
        for (double t = 0; t <= r.ticks() + 2 && !inside; t += 0.02) {
            double[] a = ArrowFlight.at(r.yaw(), r.pitch(), SPEED, 0, 0, 0, t);
            double y = 1.52 + a[1];
            inside = Math.abs(a[0]) <= 0.4 && a[2] >= 14.6 && a[2] <= 15.4 && y >= -0.1 && y <= 1.9;
        }
        // 0.2 inside the game's box is more than the widest spread offset at 15 blocks (about 0.14), so every
        // spread shot still hits the likeliest path even when the aim also covers the others
        assertTrue(inside, "arrow crosses the likeliest box inflated by 0.1, aimX " + r.aimX());
    }

    @Test
    void closeFuturesShareTheMiddle() {
        Result r = solve(List.of(path("a", 0.5, -0.5, 0, 15), path("b", 0.5, 0.5, 0, 15)), 0, OPEN);
        assertNotNull(r);
        // the middle sits 0.1 inside both inflated boxes, so most spread shots hit both; centring one never hits both
        assertTrue(Math.abs(r.aimX()) < 0.1, "aimX " + r.aimX());
        assertEquals(1.0, r.chance(), 1e-9);
    }

    @Test
    void farFuturesPickOne() {
        Result r = solve(List.of(path("a", 0.5, -1.5, 0, 15), path("b", 0.5, 1.5, 0, 15)), 0, OPEN);
        assertNotNull(r);
        assertTrue(Math.abs(Math.abs(r.aimX()) - 1.5) < 0.1, "aimX " + r.aimX());
        assertEquals(0.5, r.chance(), 1e-9);
    }

    @Test
    void spreadKeepsTheAimOnTheLikelyBody() {
        Path stand = path("keep", 0.83, 0, 0, 25);
        double[] x = new double[N], y = new double[N], z = new double[N];
        for (int i = 0; i < N; i++) {
            z[i] = 25;
            // the arrow arrives at about tick 8.7: the feet rise from 0.6 to 1.2 over ticks 6 to 9
            y[i] = 0.6 + 0.6 * Math.min(Math.max((i - 6) / 3.0, 0), 1);
        }
        Path jump = new Path("jump", 0.17, x, y, z, false);
        Result r = solve(List.of(stand, jump), 0, OPEN);
        assertNotNull(r);
        // covering both with one shot means aiming at the standing box's top edge, where spread misses it often;
        // expected 1.104, the weighted middle 0.83 * 0.9 + 0.17 * (1.2 + 0.9), clear of the 1.4 over-the-head line
        assertEquals(0.9, r.aimY(), 0.35);
        assertTrue(r.aimY() <= 1.4, "aimY " + r.aimY());
    }

    /**
     * A standing target (0.83) at 25 blocks plus a phantom jump (0.17) whose feet rise from 0.6 at tick {@code from}
     * to 1.25 at tick {@code to}; the arrow arrives at about tick 8.7.
     */
    private static Result solveWithPhantomJump(int from, int to) {
        double[] x = new double[N], y = new double[N], z = new double[N];
        for (int i = 0; i < N; i++) {
            z[i] = 25;
            y[i] = 0.6 + 0.65 * Math.min(Math.max((i - from) / (double) (to - from), 0), 1);
        }
        Result r = solve(List.of(path("keep", 0.83, 0, 0, 25), new Path("jump", 0.17, x, y, z, false)), 0, OPEN);
        assertNotNull(r);
        return r;
    }

    /** The aim stays on the standing body (feet at 0), below the 1.4 line above which live shots go over the head. */
    private static void assertOnTheStandingBody(Result r) {
        assertEquals(0.9, r.aimY(), 0.35);
        assertTrue(r.aimY() <= 1.4, "aimY " + r.aimY());
    }

    @Test
    void standingTargetWithAPhantomJumpIsShotAtTheBody() {
        // the rig's shape; the jump's lower third (feet + 1.85) covers both only if vertical scatter is
        // underestimated, and live it misses over the standing head
        assertOnTheStandingBody(solveWithPhantomJump(7, 9));
    }

    @Test
    void slowerPhantomJumpIsShotAtTheBody() {
        // a sampled grid with a cut-off tail scored the jump's lower third (1.633) as a sure hit on both, though the
        // measured scatter carries about 6 % of those shots over the standing head
        assertOnTheStandingBody(solveWithPhantomJump(7, 10));
    }

    @Test
    void slowestPhantomJumpIsShotAtTheBody() {
        // a bounded triangle in pitch has too thin a tail: it put the jump's lower third (1.525) a hair ahead of the
        // middle, though the bell-shaped live scatter sends about 3 % of those shots over the standing head
        assertOnTheStandingBody(solveWithPhantomJump(7, 11));
    }

    @Test
    void lateShortPhantomJumpIsShotAtTheBody() {
        assertOnTheStandingBody(solveWithPhantomJump(8, 10));
    }

    @Test
    void normalCdfFollowsTheBell() {
        double sd = 0.02;
        assertEquals(0.5, Intercept.normalCdf(0, sd), 1e-6);
        assertEquals(0.8413, Intercept.normalCdf(sd, sd), 1e-4);
        assertEquals(0.1587, Intercept.normalCdf(-sd, sd), 1e-4);
        assertEquals(1, Intercept.normalCdf(4 * sd, sd), 1e-4);
        assertEquals(0, Intercept.normalCdf(-4 * sd, sd), 1e-4);
        assertEquals(1, Intercept.normalCdf(6 * sd, sd), 1e-4);
        assertEquals(0, Intercept.normalCdf(-6 * sd, sd), 1e-4);
    }

    @Test
    void closedFormFlightMatchesTheStepped() {
        double yaw = 37, pitch = -12, sx = 0.1, sy = 0.08, sz = -0.2;
        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        double vx = -Math.sin(yr) * Math.cos(pr) * SPEED + sx;
        double vy = -Math.sin(pr) * SPEED + sy;
        double vz = Math.cos(yr) * Math.cos(pr) * SPEED + sz;
        for (int n = 0; n <= 40; n++) {
            double[] stepped = ArrowFlight.at(yaw, pitch, SPEED, sx, sy, sz, n);
            double[] closed = Intercept.flightPoint(vx, vy, vz, n, Math.pow(ArrowFlight.DRAG, n));
            for (int axis = 0; axis < 3; axis++) assertEquals(stepped[axis], closed[axis], 1e-9, "tick " + n);
        }
    }

    @Test
    void lightPathSeedsNothingButStillCounts() {
        Path main = path("keep", 0.99, 0, 0, 20);
        // half a block over: inside the inflated box of any shot at the main body, so it is hit along with it
        Path light = path("switch@3", 0.01, 0.5, 0, 20);
        List<Path> paths = List.of(main, light);
        // every candidate but the light path's own aim points is blocked: with no seed of its own, nothing is left
        Intercept.Blocked onlyLight = (from, to) -> Math.abs(to[0] - 0.5) > 1e-6;
        assertNull(solve(paths, 0, onlyLight));
        Result r = solve(paths, 0, OPEN);
        assertNotNull(r);
        assertEquals(1.0, r.chance(), 1e-9);
        assertSame(main, r.best());
    }

    @Test
    void lightestPathsStillSeedTheHeaviest() {
        Path heaviest = path("a", 0.02, -3, 0, 20);
        List<Path> paths = List.of(heaviest, path("b", 0.01, 0, 0, 20), path("c", 0.01, 3, 0, 20));
        // only the heaviest path's own aim points are open, and it is under SEED_WEIGHT
        Result r = solve(paths, 0, (from, to) -> Math.abs(to[0] + 3) > 1e-6);
        assertNotNull(r);
        assertSame(heaviest, r.best());
    }

    @Test
    void tinyPathsAreNotScored() {
        Path main = path("keep", 0.996, 0, 0, 20);
        Result r = solve(List.of(main, path("jump", 0.004, 0.5, 0, 20)), 0, OPEN);
        assertNotNull(r);
        // the tiny path is hit too, but under SCORE_WEIGHT it is not scored
        assertEquals(0.996, r.chance(), 1e-9);
    }

    private static Result solveHeld(List<Path> paths, double[] prev) {
        return Intercept.solve(paths, 0, 1.52, 0, SPEED, 0, 0, 0, 0, OPEN, prev);
    }

    /** Two still futures 4 blocks apart along x: no aim hits both; B is {@code gap} of weight likelier than A. */
    private static List<Path> twoModes(double gap) {
        return List.of(path("a", 0.5 - gap / 2, -2, 0, 20), path("b", 0.5 + gap / 2, 2, 0, 20));
    }

    private static double[] aimOf(Result r) {
        return new double[]{r.aimX(), r.aimY(), r.aimZ()};
    }

    @Test
    void closeCallKeepsThePreviousMode() {
        // the nominal gap is 0.05; the scattered one is about 0.05 times the hit chance, between 0.02 and 0.08
        Result free = solveHeld(twoModes(0.05), null);
        assertNotNull(free);
        assertTrue(free.aimX() > 1, "without a previous aim B wins, aim x " + free.aimX());
        assertEquals(0.05, free.chance() - 0.475, 0.01);
        Result held = solveHeld(twoModes(0.05), new double[]{-2, 0.9, 20});
        assertNotNull(held);
        assertEquals(0.05, free.expected() - held.expected(), 0.01); // inside 0.02..0.08, best near 0.5
        assertTrue(Math.abs(held.aimX() + 2) <= Intercept.HOLD_RADIUS, "stays on A, aim x " + held.aimX());
    }

    @Test
    void clearGainJumpsToTheOtherMode() {
        Result r = solveHeld(twoModes(0.3), new double[]{-2, 0.9, 20});
        assertNotNull(r);
        assertTrue(r.aimX() > 1, "B is 0.3 ahead, aim x " + r.aimX());
    }

    @Test
    void noPreviousAimIsTheArgmax() {
        Result r = solveHeld(twoModes(0.05), null);
        Result plain = solve(twoModes(0.05), 0, OPEN);
        assertEquals(plain.aimX(), r.aimX(), 0);
        assertEquals(plain.yaw(), r.yaw(), 0);
        assertEquals(plain.pitch(), r.pitch(), 0);
    }

    @Test
    void farPreviousAimDoesNotHold() {
        Result r = solveHeld(twoModes(0.05), new double[]{10, 0.9, 20});
        Result plain = solve(twoModes(0.05), 0, OPEN);
        assertEquals(plain.aimX(), r.aimX(), 0);
    }

    @Test
    void previousAimIsDroppedAfterHoldTicks() {
        double[] aim = {1, 2, 3};
        assertSame(aim, BowAim.heldAim(aim, 10, 10 + BowAim.HOLD_TICKS));
        assertNull(BowAim.heldAim(aim, 10, 10 + BowAim.HOLD_TICKS + 1));
        assertNull(BowAim.heldAim(null, 10, 10));
    }

    @Test
    void staleHoldInALowChanceSceneIsNotKept() {
        // one 0.08 path: best expected is about 0.08, the stale point 6 blocks off scores 0; gap < 0.10 but
        // more than half of best, so the jump is taken
        List<Path> paths = List.of(path("a", 0.08, 0, 0, 20));
        Result r = solveHeld(paths, new double[]{-6, 0.9, 20});
        assertNotNull(r);
        assertTrue(r.expected() > 0.05 && r.expected() < 0.10, "best expected " + r.expected());
        assertEquals(0, r.aimX(), 0.5);
    }

    @Test
    void holdRadiusIsPinnedFromBelow() {
        // prevAim 0.5 off mode A's centre: inside HOLD_RADIUS, its own candidate scores clearly below A's path
        // candidate, which is the near one (best within the radius)
        Result held = solveHeld(twoModes(0.05), new double[]{-1.5, 0.9, 20});
        assertNotNull(held);
        assertEquals(-2, held.aimX(), 0.05); // A's own point, not prevAim's
        Result own = solveHeld(List.of(path("a", 0.475, -2, 0, 20)), new double[]{-1.5, 0.9, 20});
        assertTrue(own.expected() > 0.4);
        // and without the hold B wins by the 0.05 gap, so reaching A means the radius reached 0.5
        assertTrue(solveHeld(twoModes(0.05), null).aimX() > 1);
    }
}
