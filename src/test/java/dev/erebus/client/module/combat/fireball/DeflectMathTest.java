package dev.erebus.client.module.combat.fireball;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** Pins the fireball deflect's threat test, reach window, aim, return direction and urgency order. */
class DeflectMathTest {
    private static final AABB YOU = new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3);

    /** Straight constant-speed path from {@code from} along {@code step}. */
    private static Vec3[] line(Vec3 from, Vec3 step, int ticks) {
        Vec3[] p = new Vec3[ticks + 1];
        for (int i = 0; i <= ticks; i++) p[i] = from.add(step.scale(i));
        return p;
    }

    private static Vec3 dir(float[] yp) {
        double[] d = PearlPhysics.look(yp[0], yp[1]);
        return new Vec3(d[0], d[1], d[2]);
    }

    /** Sampled ray test; the box is 1 mm roomy so a ray aimed exactly at the boundary still counts. */
    private static boolean enters(Vec3 eye, Vec3 d, Vec3 c, double reach) {
        for (double t = 0; t <= reach; t += 0.001) {
            Vec3 p = eye.add(d.scale(t));
            if (Math.abs(p.x - c.x) <= 1.501 && Math.abs(p.y - c.y) <= 1.501
                    && Math.abs(p.z - c.z) <= 1.501) return true;
        }
        return false;
    }

    @Test
    void directHitIsThreat() {
        Vec3[] path = line(new Vec3(10, 1, 0), new Vec3(-1, 0, 0), 15);
        DeflectMath.Threat t = DeflectMath.threat(path, YOU, null, 3);
        assertNotNull(t);
        assertTrue(t.direct());
        // Fireball cube edge 0.5 + margin 0.3 + half width 0.3 = 1.1 from the centre: x = 1.1 at tick 9 (from 10).
        assertEquals(9, t.impactTick());
    }

    @Test
    void passingOverheadIsNoThreat() {
        Vec3[] path = line(new Vec3(10, 5.8, 0), new Vec3(-1, 0, 0), 20);
        DeflectMath.BlockHit block = new DeflectMath.BlockHit(18, new Vec3(-8, 5.8, 0));
        assertNull(DeflectMath.threat(path, YOU, block, 3));
    }

    @Test
    void nearMissInsideDangerBoxIsThreat() {
        Vec3[] path = line(new Vec3(10, 1, 2), new Vec3(-1, -0.1, 0), 12);
        DeflectMath.BlockHit block = new DeflectMath.BlockHit(10, new Vec3(0, 0, 2));
        DeflectMath.Threat t = DeflectMath.threat(path, YOU, block, 3);
        assertNotNull(t);
        assertFalse(t.direct());
        assertEquals(10, t.impactTick());
    }

    @Test
    void ownFireballFlyingAwayIsNoThreat() {
        Vec3 eye = new Vec3(0, 1.62, 0);
        Vec3[] path = line(eye, new Vec3(0, 0, 1), 25);
        DeflectMath.BlockHit block = new DeflectMath.BlockHit(20, new Vec3(0, 1.62, 20));
        assertNull(DeflectMath.threat(path, YOU, block, 3));
    }

    @Test
    void reachWindowBounds() {
        Vec3[] path = line(new Vec3(12, 0, 0), new Vec3(-1.5, 0, 0), 8);
        DeflectMath.Window w = DeflectMath.reachWindow(path, Vec3.ZERO, 3.0, 8);
        assertNotNull(w);
        // Centre x - 1.5 <= 3.0 first holds at x = 4.5, tick 5; the path ends at the impact tick 8.
        assertEquals(5, w.first());
        assertEquals(8, w.last());
        assertNull(DeflectMath.reachWindow(path, Vec3.ZERO, 3.0, 4));
        // the cap: a fireball in reach well past tick 7 is cut at 7
        Vec3[] slow = line(new Vec3(4.4, 0, 0), new Vec3(-0.01, 0, 0), 12);
        DeflectMath.Window capped = DeflectMath.reachWindow(slow, Vec3.ZERO, 3.0, 7);
        assertNotNull(capped);
        assertEquals(0, capped.first());
        assertEquals(7, capped.last());
    }

    @Test
    void aimKeepsDesiredWhenReachable() {
        Vec3 eye = Vec3.ZERO, fb = new Vec3(3, 0, 0);
        float[] yp = DeflectMath.aim(eye, fb, new Vec3(1, 0.1, 0), 3.0);
        Vec3 want = new Vec3(1, 0.1, 0).normalize();
        double yaw = Math.toDegrees(Math.atan2(-want.x, want.z));
        double pitch = Math.toDegrees(-Math.asin(want.y));
        assertEquals(yaw, yp[0], 1e-4);
        assertEquals(pitch, yp[1], 1e-4);
    }

    @Test
    void aimBendsTowardBoxWhenNot() {
        Vec3 eye = Vec3.ZERO, fb = new Vec3(3, 0, 0);
        Vec3 desired = new Vec3(0, 0, 1);
        float[] yp = DeflectMath.aim(eye, fb, desired, 3.0);
        Vec3 d = dir(yp);
        assertTrue(enters(eye, d, fb, 3.01));
        // Not more bend than needed: turning 2 degrees back towards the desired direction loses the box.
        Vec3 back = d.scale(Math.cos(Math.toRadians(2))).add(
                desired.subtract(d.scale(d.dot(desired))).normalize().scale(Math.sin(Math.toRadians(2))));
        assertFalse(enters(eye, back, fb, 3.0));
    }

    @Test
    void aimReachesBoxAtEdgeOfReach() {
        Vec3 eye = Vec3.ZERO, fb = new Vec3(4.4, 1.4, 0);
        float[] yp = DeflectMath.aim(eye, fb, new Vec3(0, 0, 1), 3.0);
        assertTrue(enters(eye, dir(yp), fb, 3.0));
    }

    @Test
    void aimKeepsCrosshairOnCrossingFireball() {
        // A fireball crossing 2 blocks to the side and a block down, in reach from the start, with the deflect line
        // running ahead (+z) rather than at it: the view asked for each tick must still enter the box where the
        // fireball is on that tick. Aiming the ray at the box two ticks ahead loses the box it is in now.
        Vec3 eye = new Vec3(0, 1.62, 0);
        Vec3[] path = line(new Vec3(2.2, 0.8, 3.6), new Vec3(-0.31, -0.09, -0.93), 6);
        Vec3 want = new Vec3(0.1, 0, 1);
        assertFalse(enters(eye, want.normalize(), path[0], 3.0));
        for (int t = 0; t <= 5; t++) {
            float[] yp = DeflectMath.aim(eye, path[t], want, 3.0);
            assertTrue(enters(eye, dir(yp), path[t], 3.0), "tick " + t);
        }
        float[] ahead = DeflectMath.aim(eye, path[3], want, 3.0);
        assertFalse(enters(eye, dir(ahead), path[0], 3.0));
    }

    @Test
    void desiredFallsBack() {
        Vec3 at = new Vec3(0, 2, 5);
        Vec3 toThrower = DeflectMath.desiredDirection(at, new Vec3(0, 0, -1), new Vec3(0, 2, 15));
        assertEquals(0, toThrower.x, 1e-9);
        assertEquals(0, toThrower.y, 1e-9);
        assertEquals(1, toThrower.z, 1e-9);
        Vec3 reverse = DeflectMath.desiredDirection(at, new Vec3(0, 0, -2), null);
        assertEquals(1, reverse.z, 1e-9);
        Vec3 up = DeflectMath.desiredDirection(at, Vec3.ZERO, null);
        assertEquals(new Vec3(0, 1, 0), up);
        Vec3 low = DeflectMath.desiredDirection(at, Vec3.ZERO, new Vec3(0, -10, 5));
        assertEquals(-0.5, low.y, 1e-9);
        assertEquals(1, low.length(), 1e-9);
        assertEquals(0, low.x, 1e-9);
        assertTrue(low.z > 0);
        // an oblique lift keeps its heading
        Vec3 oblique = DeflectMath.desiredDirection(at, Vec3.ZERO, new Vec3(3, -10, 9));
        assertEquals(-0.5, oblique.y, 1e-9);
        assertEquals(1, oblique.length(), 1e-9);
        assertEquals(0.6 * Math.sqrt(0.75), oblique.x, 1e-9);
        assertEquals(0.8 * Math.sqrt(0.75), oblique.z, 1e-9);
    }

    @Test
    void mustHitNowOnLastTick() {
        DeflectMath.Window w = new DeflectMath.Window(2, 5);
        assertFalse(DeflectMath.mustHitNow(w, 4));
        assertTrue(DeflectMath.mustHitNow(w, 5));
        assertTrue(DeflectMath.mustHitNow(w, 6));
    }

    @Test
    void mostUrgentPicksSoonest() {
        DeflectMath.Threat a = new DeflectMath.Threat(6, Vec3.ZERO, true);
        DeflectMath.Threat b = new DeflectMath.Threat(3, Vec3.ZERO, false);
        DeflectMath.Threat c = new DeflectMath.Threat(3, Vec3.ZERO, true);
        assertEquals(1, DeflectMath.mostUrgent(List.of(a, b)));
        assertEquals(2, DeflectMath.mostUrgent(List.of(a, b, c)));
        assertEquals(-1, DeflectMath.mostUrgent(List.of()));
    }
}
