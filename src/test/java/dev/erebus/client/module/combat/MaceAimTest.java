package dev.erebus.client.module.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: where a smash aims in a hitbox, how far it leads, and the view that looks there. */
class MaceAimTest {
    /** A player-sized hitbox standing on the ground at the origin. */
    private static final AABB BOX = new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3);

    @Test
    void theAimPointIsTheMiddleAtHalfHeight() {
        Vec3 p = MaceAim.point(BOX, 0.5, Vec3.ZERO);
        assertEquals(0, p.x, 1e-9);
        assertEquals(0.9, p.y, 1e-9);
        assertEquals(0, p.z, 1e-9);
    }

    @Test
    void aBigDriftStaysInsideTheHitbox() {
        assertTrue(BOX.contains(MaceAim.point(BOX, 0.62, new Vec3(50, -50, 50))));
        assertTrue(BOX.contains(MaceAim.point(BOX, 0.62, new Vec3(-50, 50, -50))));
    }

    @Test
    void theDriftMovesThePointOnlyAsFarAsItAsks() {
        Vec3 centre = MaceAim.point(BOX, 0.5, Vec3.ZERO);
        Vec3 nudged = MaceAim.point(BOX, 0.5, new Vec3(0.05, 0.04, -0.03));
        assertEquals(0.05, nudged.x - centre.x, 1e-9);
        assertEquals(0.04, nudged.y - centre.y, 1e-9);
        assertEquals(-0.03, nudged.z - centre.z, 1e-9);
    }

    @Test
    void aBigLeadReachesTheFrontOfTheBoxButStaysInside() {
        Vec3 p = MaceAim.point(BOX, 0.62, new Vec3(3, 0.4, -3));
        assertEquals(0.24, p.x, 1e-9); // half of 0.3, less the 0.06 kept from the edge
        assertEquals(-0.24, p.z, 1e-9);
        assertTrue(BOX.contains(p));
    }

    @Test
    void aLeadThatFitsIsFollowedExactly() {
        Vec3 p = MaceAim.point(BOX, 0.5, new Vec3(0.12, 0, 0));
        assertEquals(0.12, p.x, 1e-9);
    }

    @Test
    void theArrivalDistanceMovesBothOfUs() {
        Vec3 eye = new Vec3(0, 1.2, -4);
        assertEquals(3.7, MaceAim.arrivalDistance(eye, Vec3.ZERO, BOX, Vec3.ZERO, 2), 1e-9);
        // closing at a block a tick: two ticks bring the eye to the box's own edge, 1.7 away
        assertEquals(1.7, MaceAim.arrivalDistance(eye, new Vec3(0, 0, 1), BOX, Vec3.ZERO, 2), 1e-9);
        // moving with the target at the same speed keeps the gap
        assertEquals(3.7, MaceAim.arrivalDistance(eye, new Vec3(0, 0, 1), BOX, new Vec3(0, 0, 1), 2), 1e-9);
    }

    @Test
    void theLeadMovesTheBoxByTheVelocityOverTheTicks() {
        AABB led = MaceAim.lead(BOX, new Vec3(0.2, 0, -0.1), 2);
        assertEquals(0.4, led.minX - BOX.minX, 1e-9);
        assertEquals(-0.2, led.minZ - BOX.minZ, 1e-9);
        assertSame(BOX, MaceAim.lead(BOX, new Vec3(1, 0, 0), 0)); // no lead is the same box
    }

    @Test
    void aViewStraightAheadLooksStraightAhead() {
        MaceAim.View v = MaceAim.view(Vec3.ZERO, new Vec3(0, 0, 10));
        assertEquals(0, v.yaw(), 1e-4);
        assertEquals(0, v.pitch(), 1e-4);
    }

    @Test
    void aViewUpAndToTheWestHasTheRightAngles() {
        MaceAim.View v = MaceAim.view(Vec3.ZERO, new Vec3(-10, 10, 0));
        assertEquals(90, v.yaw(), 1e-4);
        assertEquals(-45, v.pitch(), 1e-4);
    }

    @Test
    void theViewToTheAimPointHitsTheBox() {
        Vec3 eye = new Vec3(0, 1.2, -3);
        Vec3 point = MaceAim.point(BOX, 0.62, new Vec3(0.05, 0.03, -0.02));
        MaceAim.View v = MaceAim.view(eye, point);
        Vec3 dir = Vec3.directionFromRotation(v.pitch(), v.yaw());
        assertTrue(MaceAim.hits(BOX, eye, eye.add(dir.scale(10))));
    }

    @Test
    void aRayBesideTheBoxMissesIt() {
        Vec3 eye = new Vec3(0, 1.2, -3);
        assertFalse(MaceAim.hits(BOX, eye, new Vec3(5, 1.2, -3)));
    }

    @Test
    void anEyeInsideTheBoxAlwaysHits() {
        assertTrue(MaceAim.hits(BOX, new Vec3(0, 1, 0), new Vec3(0, 1, 5)));
    }

    @Test
    void aRayThroughAnyPartOfTheBoxIsOnIt() {
        Vec3 eye = new Vec3(0, 1.2, -4);
        assertEquals(0, MaceAim.angleTo(BOX, eye, new Vec3(0, 0, 1)), 1e-9); // the middle
        assertEquals(0, MaceAim.angleTo(BOX, eye, new Vec3(0.2, -1.1, 4.3)), 1e-9); // a foot
        assertEquals(0, MaceAim.angleTo(BOX, eye, new Vec3(-0.2, 0.4, 4.2)), 1e-9); // a shoulder
    }

    @Test
    void aRayBesideTheBoxIsMeasuredToItsNearestEdge() {
        // 0.6 across, so the ray misses the 0.3 side by 0.3: the nearest part is the near edge, at the eye's height
        Vec3 eye = new Vec3(0.6, 0.9, -4);
        assertEquals(Math.toDegrees(Math.atan2(0.3, 4.3)), MaceAim.angleTo(BOX, eye, new Vec3(0, 0, 1)), 1e-6);
    }

    @Test
    void aBoxBehindTheViewIsMoreThanAHalfTurnAway() {
        assertTrue(MaceAim.angleTo(BOX, new Vec3(0, 0.9, -4), new Vec3(0, 0, -1)) > 90);
    }
}
