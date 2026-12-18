package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
        return Intercept.solve(paths, 0, 1.52, 0, SPEED, 0, 0, 0, lead, blocked);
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
    void likeliestPathIsKeptClearOfTheEdge() {
        Path main = path("a", 0.6, 0, 0, 15);
        Result r = solve(List.of(main, path("b", 0.2, 0.9, 0, 15), path("c", 0.2, 0.9, 0, 15)), 0, OPEN);
        assertNotNull(r);
        boolean inside = false;
        for (double t = 0; t <= r.ticks() + 2 && !inside; t += 0.02) {
            double[] a = ArrowFlight.at(r.yaw(), r.pitch(), SPEED, 0, 0, 0, t);
            double y = 1.52 + a[1];
            inside = Math.abs(a[0]) <= 0.35 && a[2] >= 14.65 && a[2] <= 15.35 && y >= -0.05 && y <= 1.85;
        }
        assertTrue(inside, "arrow crosses the likeliest box inflated by 0.05");
    }

    @Test
    void edgeOnlyHitsEarnNothing() {
        Result r = solve(List.of(path("a", 0.5, -0.5, 0, 20), path("b", 0.5, 0.5, 0, 20)), 0, OPEN);
        assertNotNull(r);
        // the middle only grazes both boxes' edges (0.5 away, robust reach 0.35); centring one path hits it robustly
        assertEquals(0.5, r.chance(), 1e-9);
        assertTrue(Math.abs(Math.abs(r.aimX()) - 0.5) < 0.05, "aimX " + r.aimX());
    }
}
