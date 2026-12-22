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

/** Pins the fireball deflect's threat tests, reach window, aim, return direction and urgency order. */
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

    private static final Vec3 FEET = new Vec3(0, 0, 0);
    private static final Vec3 EYE = new Vec3(0, 1.62, 0);
    /** BedWars1058's fireball: explosion power 3 pushes up to 6 blocks from your feet. */
    private static final double REACH_6 = 6;

    /** A near miss of a path seen moving along {@code step} before now. */
    private static DeflectMath.Threat near(Vec3[] path, Vec3 step, DeflectMath.Burst burst, double blastReach) {
        return DeflectMath.nearMiss(path, path[0].subtract(step), FEET, EYE, burst, blastReach);
    }

    @Test
    void directHitIsThreat() {
        Vec3[] path = line(new Vec3(10, 1, 0), new Vec3(-1, 0, 0), 15);
        DeflectMath.Threat t = DeflectMath.direct(path, YOU, null);
        assertNotNull(t);
        assertEquals(DeflectMath.Kind.DIRECT, t.kind());
        // Fireball cube edge 0.5 + margin 0.3 + half width 0.3 = 1.1 from the centre: x = 1.1 at tick 9 (from 10).
        assertEquals(9, t.impactTick());
        assertEquals(8, t.lastHitTick()); // contact on tick 9: it last exists on tick 8
    }

    @Test
    void aBlockBeforeYouIsNoDirectHit() {
        Vec3[] path = line(new Vec3(10, 1, 0), new Vec3(-1, 0, 0), 15);
        assertNull(DeflectMath.direct(path, YOU, new DeflectMath.Burst(7, new Vec3(3.5, 0.5, 0))));
    }

    @Test
    void passingHighOverheadIsNeverInReach() {
        // 7 blocks above the feet: the pick box stays 3.88 above the eye, and it bursts 10.6 blocks away
        Vec3 step = new Vec3(-1, 0, 0);
        Vec3[] path = line(new Vec3(10, 7, 0), step, 20);
        DeflectMath.Burst burst = new DeflectMath.Burst(18, new Vec3(-8, 7, 0));
        assertNull(DeflectMath.direct(path, YOU, burst));
        DeflectMath.Threat t = near(path, step, burst, REACH_6);
        assertNotNull(t);
        assertEquals(DeflectMath.Kind.PASS, t.kind());
        assertNull(DeflectMath.reachWindow(path, EYE, 3, t.lastHitTick()));
    }

    @Test
    void blastCountsByDistanceFromYourFeet() {
        Vec3 step = new Vec3(-1, -0.1, 0);
        Vec3[] path = line(new Vec3(10, 1.5, 5), step, 12);
        DeflectMath.Threat t = near(path, step, new DeflectMath.Burst(10, new Vec3(0, 0, 5)), REACH_6);
        assertNotNull(t);
        assertEquals(DeflectMath.Kind.BLAST, t.kind());
        assertEquals(10, t.impactTick());
        assertEquals(9, t.lastHitTick());
        assertEquals(5, t.distance(), 1e-9);
        // a sphere, not a box: 5 on two axes is 7.07 away
        DeflectMath.Threat corner = near(path, step, new DeflectMath.Burst(10, new Vec3(5, 0, 5)), REACH_6);
        assertTrue(corner == null || corner.kind() != DeflectMath.Kind.BLAST);
        // a ghast's reaches 2: the same blast is no threat, though the fireball still comes past
        DeflectMath.Threat ghast = near(path, step, new DeflectMath.Burst(12, new Vec3(-2, 0, 5)), 2);
        assertNotNull(ghast);
        assertEquals(DeflectMath.Kind.PASS, ghast.kind());
    }

    @Test
    void aBlastFiveBlocksShortCannotBeHit() {
        Vec3 step = new Vec3(0, -0.1, -1);
        Vec3[] path = line(new Vec3(0, 2, 15), step, 12);
        DeflectMath.Threat t = near(path, step, new DeflectMath.Burst(10, new Vec3(0, 0, 5)), REACH_6);
        assertNotNull(t);
        assertEquals(DeflectMath.Kind.BLAST, t.kind());
        assertNull(DeflectMath.reachWindow(path, EYE, 3, t.lastHitTick()));
        // three blocks short it is in reach before it bursts
        Vec3[] closer = line(new Vec3(0, 2, 13), step, 12);
        t = near(closer, step, new DeflectMath.Burst(10, new Vec3(0, 0, 3)), REACH_6);
        assertNotNull(DeflectMath.reachWindow(closer, EYE, 3, t.lastHitTick()));
    }

    @Test
    void aPassByEndsAtItsClosestApproach() {
        // over the void: nothing to burst on. 3 blocks to the side, abreast of you on tick 10
        Vec3 step = new Vec3(0, 0, -1);
        Vec3[] path = line(new Vec3(3, 1.62, 10), step, 30);
        DeflectMath.Threat t = near(path, step, null, REACH_6);
        assertNotNull(t);
        assertEquals(DeflectMath.Kind.PASS, t.kind());
        assertEquals(10, t.impactTick());
        assertEquals(10, t.lastHitTick());
        DeflectMath.Window w = DeflectMath.reachWindow(path, EYE, 3, t.lastHitTick());
        assertNotNull(w);
        assertEquals(10, w.last());
    }

    @Test
    void aPassByStillCountsOnTheTickItIsClosest() {
        Vec3 step = new Vec3(0, 0, -1);
        DeflectMath.Threat abreast = near(line(new Vec3(3, 1.62, 0), step, 30), step, null, REACH_6);
        assertNotNull(abreast);
        assertEquals(0, abreast.lastHitTick());
        // a tick later it is on its way out
        assertNull(near(line(new Vec3(3, 1.62, -1), step, 30), step, null, REACH_6));
        // one just thrown beside you has not come closer yet: nothing says it was ever coming at you
        assertNull(DeflectMath.nearMiss(line(new Vec3(3, 1.62, 0), step, 30), null, FEET, EYE, null, REACH_6));
    }

    @Test
    void aFireballThatBurstsBeforeItPassesIsNoPassBy() {
        // a ghast's bursts on a wall 4 blocks in front: in reach on the way, but harmless there
        Vec3 step = new Vec3(0, 0, -1);
        Vec3[] path = line(new Vec3(0, 1.62, 14), step, 30);
        assertNull(near(path, step, new DeflectMath.Burst(10, new Vec3(0, 1.12, 4)), 2));
    }

    @Test
    void ownFireballFlyingAwayIsNoThreat() {
        Vec3 step = new Vec3(0, 0, 1);
        Vec3[] path = line(EYE, step, 25);
        DeflectMath.Burst burst = new DeflectMath.Burst(20, new Vec3(0, 1.62, 20));
        assertNull(DeflectMath.direct(path, YOU, burst));
        assertNull(DeflectMath.nearMiss(path, null, FEET, EYE, burst, REACH_6)); // just thrown: no tick before this one
        assertTrue(DeflectMath.leaving(path, null, EYE));
        assertFalse(DeflectMath.leaving(line(new Vec3(0, 1.62, 9), new Vec3(0, 0, -1), 9), null, EYE));
    }

    @Test
    void burstsOnAnotherEntityFirst() {
        // the path is of centres, the game tests from the feet half a block lower, with boxes grown by 0.3
        Vec3[] path = line(new Vec3(0.5, 1.5, 10), new Vec3(0, 0, -1), 12);
        DeflectMath.Burst wall = new DeflectMath.Burst(11, new Vec3(0.5, 1, -0.5));
        AABB mate = new AABB(0.2, 0, 3.7, 0.8, 1.8, 4.3);
        DeflectMath.Burst b = DeflectMath.firstBurst(path, wall, List.of(mate));
        assertEquals(6, b.tick());
        assertEquals(4.6, b.point().z, 1e-6);
        assertEquals(1, b.point().y, 1e-6);
        // the nearer of two, whatever the order; one behind the wall or beside the path changes nothing
        AABB nearer = mate.move(0, 0, 3);
        assertEquals(3, DeflectMath.firstBurst(path, wall, List.of(mate, nearer)).tick());
        assertEquals(wall, DeflectMath.firstBurst(path, wall, List.of(mate.move(0, 0, -6), mate.move(2, 0, 0))));
        assertNull(DeflectMath.firstBurst(path, null, List.of()));
    }

    @Test
    void onlyTicksWithAClearPickCount() {
        DeflectMath.Window w = new DeflectMath.Window(2, 8);
        assertEquals(w, DeflectMath.clearTicks(w, t -> true));
        assertEquals(new DeflectMath.Window(4, 6), DeflectMath.clearTicks(w, t -> t >= 4 && t <= 6));
        assertNull(DeflectMath.clearTicks(w, t -> t < 2 || t > 8)); // behind a wall the whole way
        assertNull(DeflectMath.clearTicks(null, t -> true));
    }

    @Test
    void pickPointIsWhereTheViewEntersThePickBox() {
        Vec3 p = DeflectMath.pickPoint(Vec3.ZERO, new Vec3(4, 0, 0), new Vec3(1, 0, 0), 3);
        assertEquals(2.5, p.x, 1e-9);
        // a view a hair off the box still gives the nearest point of it
        Vec3 off = DeflectMath.pickPoint(Vec3.ZERO, new Vec3(4, 0, 0), new Vec3(0, 0, 1), 3);
        assertEquals(2.5, off.x, 1e-9);
        // with the eye inside the box nothing can be in between
        assertEquals(Vec3.ZERO, DeflectMath.pickPoint(Vec3.ZERO, new Vec3(1, 0, 0), new Vec3(0, 0, 1), 3));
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
    void yourOwnSidesHitIsTheGamesOwnTest() {
        Vec3 step = new Vec3(0, 0, -1);
        for (double aside : new double[]{0, 0.5, 0.59}) {
            Vec3[] path = line(new Vec3(aside, 1.5, 10), step, 15);
            DeflectMath.Threat t = DeflectMath.directExact(path, YOU, null);
            assertNotNull(t, "aside " + aside);
            assertEquals(DeflectMath.Kind.DIRECT, t.kind());
            assertEquals(10, t.impactTick()); // the box grown by 0.3 starts at z 0.6
        }
        // past the shoulder: the game misses you there, though the wider test for an opponent's counts it
        for (double aside : new double[]{0.65, 0.8, 1.09}) {
            Vec3[] path = line(new Vec3(aside, 1.5, 10), step, 15);
            assertNull(DeflectMath.directExact(path, YOU, null), "aside " + aside);
            assertNotNull(DeflectMath.direct(path, YOU, null), "aside " + aside);
        }
        assertNull(DeflectMath.directExact(line(new Vec3(0, 1.5, 10), step, 15), YOU,
                new DeflectMath.Burst(5, new Vec3(0, 1, 5.5))));
    }

    @Test
    void aNearMissIsAimedAtInsideItsBox() {
        // 2.1 beside you: the edge of the box at the edge of reach is 11.5 degrees off, and 11.1 was a miss in game
        Vec3 box = new Vec3(-2.1, 1.62, 3.6), ahead = new Vec3(0, 0, 1);
        Vec3 edge = DeflectMath.view(DeflectMath.Kind.DIRECT, EYE, box, ahead, 3, box, (from, dir) -> true);
        Vec3 inside = DeflectMath.view(DeflectMath.Kind.BLAST, EYE, box, ahead, 3, box, (from, dir) -> true);
        assertEquals(11.54, DeflectMath.angles(edge)[0], 0.1);
        assertTrue(DeflectMath.angles(inside)[0] > 15);
        assertTrue(DeflectMath.picks(EYE, inside, box, 3));
        // only the very edge in reach: still on it
        Vec3 far = new Vec3(-2.1, 1.62, 4.4);
        assertTrue(enters(EYE, DeflectMath.view(DeflectMath.Kind.BLAST, EYE, far, ahead, 3, far, (f, d) -> true), far,
                3.001));
    }

    @Test
    void aViewThatBurstsItBesideYouIsRaised() {
        Vec3 box = new Vec3(0, 1.2, 3);
        Vec3 down = new Vec3(0, -0.3, 1).normalize();
        Vec3 kept = DeflectMath.view(DeflectMath.Kind.BLAST, EYE, box, down, 3, box, (from, dir) -> true);
        assertEquals(down.y, kept.y, 1e-9);
        // the ground is hit by anything looking down: just as far up as it takes, still on the fireball
        Vec3 up = DeflectMath.view(DeflectMath.Kind.BLAST, EYE, box, down, 3, box, (from, dir) -> dir.y >= 0);
        assertTrue(up.y >= 0 && up.y < 0.06, "y " + up.y);
        assertTrue(DeflectMath.picks(EYE, up, box, 3));
        // nothing on the box helps: any hit is better than none
        Vec3 none = DeflectMath.view(DeflectMath.Kind.BLAST, EYE, box, down, 3, box, (from, dir) -> false);
        assertEquals(down.y, none.y, 1e-9);
    }

    @Test
    void mostUrgentRanksDirectThenNearerBlastThenPassBy() {
        DeflectMath.Threat late = threat(6, DeflectMath.Kind.DIRECT, 0), soon = threat(3, DeflectMath.Kind.DIRECT, 0);
        DeflectMath.Threat weak = threat(1, DeflectMath.Kind.BLAST, 5), strong = threat(4, DeflectMath.Kind.BLAST, 2);
        DeflectMath.Threat pass = threat(0, DeflectMath.Kind.PASS, 1), later = threat(2, DeflectMath.Kind.PASS, 1);
        assertEquals(1, DeflectMath.mostUrgent(List.of(late, soon)));
        assertEquals(2, DeflectMath.mostUrgent(List.of(pass, strong, late))); // a hit first, even when it lands later
        assertEquals(1, DeflectMath.mostUrgent(List.of(weak, strong)));       // the nearer blast pushes harder
        assertEquals(1, DeflectMath.mostUrgent(List.of(pass, weak)));
        assertEquals(1, DeflectMath.mostUrgent(List.of(later, pass)));
        assertEquals(1, DeflectMath.mostUrgent(List.of(threat(4, DeflectMath.Kind.BLAST, 2),
                threat(3, DeflectMath.Kind.BLAST, 2)))); // as near: the sooner one
        assertEquals(-1, DeflectMath.mostUrgent(List.of()));
    }

    private static DeflectMath.Threat threat(int tick, DeflectMath.Kind kind, double distance) {
        return new DeflectMath.Threat(tick, Vec3.ZERO, kind, distance);
    }
}
