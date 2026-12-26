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
    void theLeadMovesTheBoxByTheVelocityOverTheTicks() {
        AABB led = MaceAim.lead(BOX, new Vec3(0.2, 0, -0.1), 2);
        assertEquals(0.4, led.minX - BOX.minX, 1e-9);
        assertEquals(-0.2, led.minZ - BOX.minZ, 1e-9);
        assertSame(BOX, MaceAim.lead(BOX, new Vec3(1, 0, 0), 0)); // no lead is the same box
    }

    @Test
    void anEyeAboveTheBoxAimsAtTheHeadWhereThePickReaches() {
        Vec3 eye = new Vec3(0, 3.0, -2.5);
        double height = MaceAim.heightFor(BOX, eye);
        assertTrue(height > 0.8);
        Vec3 head = MaceAim.point(BOX, height, Vec3.ZERO);
        Vec3 torso = MaceAim.point(BOX, 0.62, Vec3.ZERO);
        assertTrue(eye.distanceTo(head) < 3.0, "the head is within the pick reach");
        assertTrue(eye.distanceTo(torso) > 3.0, "the torso is not, so a fixed torso aim misses");
    }

    @Test
    void anEyeBelowTheBoxAimsAtTheFeet() {
        Vec3 eye = new Vec3(0, -1.0, -2.5);
        assertTrue(MaceAim.heightFor(BOX, eye) < 0.2);
    }

    @Test
    void theNearestPointFromAboveAimsAtTheTopOfTheHead() {
        Vec3 eye = new Vec3(0, 3.0, -2.7);
        Vec3 p = MaceAim.nearest(BOX, eye, MaceAim.heightFor(BOX, eye));
        assertTrue(eye.distanceTo(p) < 3.0);
        assertTrue(BOX.contains(p));
    }

    @Test
    void theNearestPointShortensTheRayToTheBox() {
        Vec3 eye = new Vec3(0, 1.1, -3.2);
        Vec3 centre = MaceAim.point(BOX, 0.62, Vec3.ZERO);
        Vec3 near = MaceAim.nearest(BOX, eye, 0.62);
        assertTrue(eye.distanceTo(centre) > 3.0, "the middle is past the pick reach");
        assertTrue(eye.distanceTo(near) < 3.0, "the near face is inside it");
        assertTrue(BOX.contains(near));
    }

    @Test
    void theNextTicksPointIsInBothBoxesWhileTheyOverlap() {
        // a strafe of 0.28 a tick: the boxes overlap by 0.32, so the point must be on the target whether they carry on
        // or stop dead. The old lead on top of the already-led box put it 0.06-0.2 outside the box they stopped in.
        AABB next = BOX.move(0.28, 0, 0);
        for (int lead = 0; lead <= 4; lead++) {
            Vec3 p = MaceAim.nextPoint(BOX, next, 0.62, new Vec3(0.28, 0, 0), lead);
            assertTrue(BOX.contains(p), "stopped, lead " + lead);
            assertTrue(next.contains(p), "carried on, lead " + lead);
        }
    }

    @Test
    void theNextTicksPointStaysInsideWhenTheTargetFallsTowardsYou() {
        AABB next = BOX.move(0.1, -0.3, 0.1);
        Vec3 p = MaceAim.nextPoint(BOX, next, 0.62, new Vec3(0.1, -0.3, 0.1), 4);
        assertTrue(BOX.contains(p));
        assertTrue(next.contains(p));
    }

    @Test
    void theNextTicksPointStaysInBothBoxesWhenTheTargetRises() {
        AABB next = BOX.move(0, 1.0, 0);
        Vec3 p = MaceAim.nextPoint(BOX, next, 0.62, new Vec3(0, 1.0, 0), 1);
        assertTrue(BOX.contains(p));
        assertTrue(next.contains(p));
    }

    @Test
    void theAimPointIsTheNextTicksPointForAMovingTarget() {
        AABB next = BOX.move(0.28, 0, 0);
        Vec3 eye = new Vec3(0, 1.2, -2.5);
        Vec3 p = MaceAim.aimPoint(BOX, next, eye, new Vec3(0.28, 0, 0), 1, 3);
        assertTrue(BOX.contains(p));
        assertTrue(next.contains(p));
    }

    @Test
    void aTargetBelowAndInFrontCountsPastTheAimCone() {
        Vec3 eye = new Vec3(0, 3.0, 0);
        assertTrue(MaceAim.below(BOX.move(0, -1.5, 1.2), eye, 0)); // ahead and under
        assertFalse(MaceAim.below(BOX.move(0, -1.5, -1.2), eye, 0)); // behind: no spin
        assertTrue(MaceAim.below(BOX.move(0, -1.5, 0), eye, 0)); // right under, whatever way you face
        assertFalse(MaceAim.below(BOX.move(0, -1.5, 4), eye, 0)); // too far across
        assertFalse(MaceAim.below(BOX, new Vec3(0, 1.6, 0), 0)); // the same level
    }

    @Test
    void anEyeAboveAndForwardStillLooksDownOntoTheBox() {
        Vec3 eye = new Vec3(0, 2.6, -1.2);
        Vec3 p = MaceAim.aimPoint(BOX, BOX, eye, Vec3.ZERO, 1, 3);
        MaceAim.View v = MaceAim.view(eye, p);
        assertTrue(v.pitch() > 30f, "the look is down: " + v.pitch());
        assertTrue(MaceAim.hits(BOX, eye, p));
    }

    @Test
    void theAimPointAtTheEdgeOfReachUsesTheNearFace() {
        Vec3 eye = new Vec3(0, 1.1, -3.2);
        Vec3 p = MaceAim.aimPoint(BOX, BOX, eye, Vec3.ZERO, 1, 3);
        assertTrue(eye.distanceTo(p) < 3.0);
    }

    @Test
    void aStepWiderThanTheBoxStillAimsAtTheNextBox() {
        AABB next = BOX.move(0.6, 0, 0); // a sprint jump: the boxes only touch
        Vec3 p = MaceAim.nextPoint(BOX, next, 0.62, new Vec3(0.6, 0, 0), 1);
        assertTrue(next.contains(p));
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

    @Test
    void turningOntoSomeoneYouFlewOverIsAHalfTurnOfTheMouse() {
        // eye 3 up and 1 past them, still looking down ahead: 40 or so degrees across the sky, but the yaw has to go
        // round
        Vec3 eye = new Vec3(0, 4.8, 1);
        MaceAim.View to = MaceAim.facing(BOX, eye, MaceAim.point(BOX, 0.95, null), 0, 3, null);
        assertEquals(180, Math.abs(to.yaw()), 1e-3);
        assertTrue(MaceAim.travel(0, 60, to) >= 180);
        assertTrue(MaceAim.angleTo(BOX, eye, Vec3.directionFromRotation(60, 0)) < 60);
    }

    @Test
    void straightOverThemTheYawStays() {
        MaceAim.View to = MaceAim.facing(BOX, new Vec3(0.1, 4.8, 0.1), MaceAim.point(BOX, 0.95, null), 37, 3,
                new Vec3(0.02, -1, 0));
        assertEquals(37, to.yaw(), 1e-6);
        assertEquals(89.9f, to.pitch(), 1e-3);
    }

    @Test
    void overThemButStillDriftingTheYawGoesToTheSideTheyWillBeOn() {
        MaceAim.View to = MaceAim.facing(BOX, new Vec3(0.1, 4.8, 0.1), MaceAim.point(BOX, 0.95, null), 0, 3,
                new Vec3(0, -1, 0.2));
        assertEquals(180, Math.abs(to.yaw()), 1e-3);
    }

    @Test
    void crossingIsEndingUpOnTheirOtherSide() {
        Vec3 before = new Vec3(0, 9, -1);
        assertTrue(MaceAim.crosses(before, BOX, new Vec3(0, 4, 1), BOX));
        assertFalse(MaceAim.crosses(before, BOX, new Vec3(0, 4, -0.8), BOX));
        assertTrue(MaceAim.crosses(before, BOX, new Vec3(0, 4, -0.2), BOX)); // over them counts
        // they can be the one who runs through under you
        assertTrue(MaceAim.crosses(before, BOX, before, BOX.move(0, 0, -3)));
    }

    @Test
    void atTheEdgeOfReachTheAimGoesAsFarInAsTheReachAllows() {
        // from almost straight above and a little to the side, at the edge of reach: the shallow-water miss
        AABB head = new AABB(0.2, -61, 0.2, 0.8, -59.2, 0.8);
        Vec3 eye = new Vec3(-0.065, -56.6, 1.067);
        Vec3 edge = MaceAim.nearest(head, eye, 0.95);
        Vec3 middle = MaceAim.point(head, 0.95, null);
        Vec3 in = MaceAim.inward(edge, middle, eye, 2.9);
        assertTrue(eye.distanceTo(in) <= 2.9 + 1e-9, "still in reach");
        assertTrue(in.distanceTo(middle) < edge.distanceTo(middle), "further in than the edge");
        // with the reach to spare, it goes all the way to the middle
        assertEquals(middle.x, MaceAim.inward(edge, middle, eye, 10).x, 1e-9);
        // with none to spare, the edge stays
        Vec3 far = new Vec3(-3, -55, 3);
        assertEquals(edge, MaceAim.inward(edge, middle, far, 0.5));
    }
}
