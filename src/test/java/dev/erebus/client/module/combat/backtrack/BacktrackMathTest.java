package dev.erebus.client.module.combat.backtrack;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure Backtrack timing, ping formula and geometry checks. */
class BacktrackMathTest {
    @Test
    void singleHitLeadIsOneTickPerFiftyMsOfHold() {
        assertEquals(0, BacktrackMath.singleHitLeadTicks(0));
        assertEquals(1, BacktrackMath.singleHitLeadTicks(50));
        assertEquals(3, BacktrackMath.singleHitLeadTicks(150));
        assertEquals(3, BacktrackMath.singleHitLeadTicks(101));
        assertEquals(6, BacktrackMath.singleHitLeadTicks(300));
        assertEquals(6, BacktrackMath.singleHitLeadTicks(900)); // capped like the hold
        assertEquals(0, BacktrackMath.singleHitLeadTicks(Double.NaN));
    }

    @Test
    void singleHitWaitsOutHurtImmunityAndTheServersAnswer() {
        long wait = 200_000_000L;
        // still immune: wait however long it has been
        assertFalse(BacktrackMath.singleHitReady(8, 3, true, 1_000_000_000L, wait));
        // immunity nearly over after a hurt was seen: start
        assertTrue(BacktrackMath.singleHitReady(3, 3, true, 0, wait));
        // no hurt seen yet: the damage event may still be coming
        assertFalse(BacktrackMath.singleHitReady(0, 3, false, wait - 1, wait));
        // no hurt seen after the wait: the hit did not land, the target is hittable now
        assertTrue(BacktrackMath.singleHitReady(0, 3, false, wait, wait));
    }

    @Test
    void unknownPingUsesMaxDelay() {
        assertEquals(200, BacktrackMath.adaptiveDelayMs(-1, 50, 200), 1e-9);
        assertEquals(200, BacktrackMath.adaptiveDelayMs(Double.NaN, 50, 200), 1e-9);
    }

    @Test
    void zeroPingUsesMaxDelay() {
        assertEquals(200, BacktrackMath.adaptiveDelayMs(0, 50, 200), 1e-9);
    }

    @Test
    void adaptiveDelaySubtractsHalfTheRoundTrip() {
        assertEquals(150, BacktrackMath.adaptiveDelayMs(100, 50, 200), 1e-9);
        assertEquals(175, BacktrackMath.adaptiveDelayMs(50, 50, 200), 1e-9);
    }

    @Test
    void highPingClampsToMinDelay() {
        assertEquals(50, BacktrackMath.adaptiveDelayMs(600, 50, 200), 1e-9);
    }

    @Test
    void reversedBoundsAreNormalized() {
        // low=100, high=300, ping 100 subtracts 50 -> 250
        assertEquals(250, BacktrackMath.adaptiveDelayMs(100, 300, 100), 1e-9);
    }

    @Test
    void millisecondsConvertAndClamp() {
        assertEquals(150_000_000L, BacktrackMath.msToNanos(150));
        assertEquals(0, BacktrackMath.msToNanos(-5));
        assertEquals(0, BacktrackMath.msToNanos(Double.NaN));
    }

    @Test
    void holdIsClampedToTheSafeWindow() {
        assertEquals(150, BacktrackMath.clampHoldMs(150), 1e-9);
        assertEquals(BacktrackMath.MAX_HOLD_MS, BacktrackMath.clampHoldMs(1000), 1e-9);
        assertEquals(0, BacktrackMath.clampHoldMs(-10), 1e-9);
        assertEquals(0, BacktrackMath.clampHoldMs(Double.NaN), 1e-9);
        assertEquals(300, BacktrackMath.MAX_HOLD_MS, 1e-9);
    }

    @Test
    void boxAndRangeUseEyeToBoxDistance() {
        AABB box = BacktrackMath.boxAt(0.6, 1.8, new Vec3(10, 64, 20));
        assertEquals(9.7, box.minX, 1e-9);
        assertEquals(10.3, box.maxX, 1e-9);
        assertEquals(64.0, box.minY, 1e-9);
        assertEquals(65.8, box.maxY, 1e-9);
        assertEquals(19.7, box.minZ, 1e-9);
        assertEquals(20.3, box.maxZ, 1e-9);

        Vec3 eye = new Vec3(10, 65.8, 22);
        assertEquals(1.7, BacktrackMath.eyeDistance(eye, box), 1e-9);
        assertTrue(BacktrackMath.inRange(eye, box, 1.7));
        assertFalse(BacktrackMath.inRange(eye, box, 1.69));
    }

    @Test
    void rayHitsBoxAtTheEntryDistance() {
        AABB box = new AABB(-0.3, 0, 1.7, 0.3, 1.8, 2.3);
        Vec3 eye = new Vec3(0, 1.0, 0);
        assertEquals(1.7, BacktrackMath.rayBoxDistance(eye, new Vec3(0, 0, 1), box), 1e-9);
        assertEquals(1.7, BacktrackMath.rayBoxDistance(new Vec3(0, 1.0, 4), new Vec3(0, 0, -1), box), 1e-9);
    }

    @Test
    void rayMissesBoxOffAxisBehindAndAbove() {
        AABB box = new AABB(-0.3, 0, 1.7, 0.3, 1.8, 2.3);
        Vec3 eye = new Vec3(0, 1.0, 0);
        assertEquals(-1, BacktrackMath.rayBoxDistance(eye, new Vec3(1, 0, 0), box), 1e-9);
        assertEquals(-1, BacktrackMath.rayBoxDistance(eye, new Vec3(0, 0, -1), box), 1e-9);
        assertEquals(-1, BacktrackMath.rayBoxDistance(new Vec3(1.0, 1.0, 0), new Vec3(0, 0, 1), box), 1e-9);
        assertEquals(-1, BacktrackMath.rayBoxDistance(new Vec3(0, 2.5, 0), new Vec3(0, 0, 1), box), 1e-9);
    }

    @Test
    void rayFromInsideTheBoxHitsAtZero() {
        AABB box = new AABB(-0.3, 0, 1.7, 0.3, 1.8, 2.3);
        assertEquals(0, BacktrackMath.rayBoxDistance(new Vec3(0, 1.0, 2.0), new Vec3(0, 0, 1), box), 1e-9);
    }

    @Test
    void hitLandsOnlyWhenOnTargetInReachAndUnblocked() {
        AABB box = new AABB(-0.3, 0, 1.7, 0.3, 1.8, 2.3);
        Vec3 eye = new Vec3(0, 1.0, 0);
        Vec3 dir = new Vec3(0, 0, 1);
        assertTrue(BacktrackMath.hitLands(eye, dir, box, 2.8, -1));
        assertFalse(BacktrackMath.hitLands(eye, dir, box, 1.5, -1), "box out of reach");
        assertFalse(BacktrackMath.hitLands(eye, dir, box, -1, -1), "negative reach");
        assertFalse(BacktrackMath.hitLands(eye, new Vec3(1, 0, 0), box, 2.8, -1), "off the crosshair");
        assertFalse(BacktrackMath.hitLands(eye, dir, box, 2.8, 1.0), "block in front");
        assertFalse(BacktrackMath.hitLands(eye, dir, box, 2.8, 1.69 * 1.69), "block just in front");
        assertTrue(BacktrackMath.hitLands(eye, dir, box, 2.8, 1.7 * 1.7), "block at the box");
        assertTrue(BacktrackMath.hitLands(eye, dir, box, 2.8, 2.5 * 2.5), "block behind the box");
    }

    @Test
    void safeHitNeedsTheShrunkBoxNotJustItsEdge() {
        AABB box = new AABB(-0.3, 0, 1.7, 0.3, 1.8, 2.3);
        Vec3 dir = new Vec3(0, 0, 1);
        // A ray just inside the raw top face hits the server box, but not the shrunken safe box.
        Vec3 nearTop = new Vec3(0, 1.79, 0);
        assertTrue(BacktrackMath.hitLands(nearTop, dir, box, 2.8, -1));
        assertFalse(BacktrackMath.hitLandsSafe(nearTop, dir, box, 2.8, -1, BacktrackMath.HIT_BOX_MARGIN));

        // A ray through the middle passes both checks.
        Vec3 middle = new Vec3(0, 1.0, 0);
        assertTrue(BacktrackMath.hitLandsSafe(middle, dir, box, 2.8, -1, BacktrackMath.HIT_BOX_MARGIN));
        assertFalse(BacktrackMath.hitLandsSafe(middle, dir, box, 1.5, -1, BacktrackMath.HIT_BOX_MARGIN));
    }

    @Test
    void diagonalRayUsesUnitDirection() {
        AABB box = new AABB(0.5, 0, 0.5, 1.5, 1, 1.5);
        Vec3 eye = new Vec3(0, 0.5, 0);
        Vec3 dir = new Vec3(1, 0, 1).normalize();
        // Enters at (0.5, 0.5, 0.5): 0.5 * sqrt(2) blocks from the eye.
        assertEquals(Math.sqrt(0.5), BacktrackMath.rayBoxDistance(eye, dir, box), 1e-9);
    }

    @Test
    void realCloserOnlyWhenTheRealBoxIsNearerThanTheShownOne() {
        Vec3 eye = new Vec3(0, 1.62, 0);
        Vec3 shown = new Vec3(3, 0, 0);
        // moving away: the shown (held) box is nearer, keep holding
        assertFalse(BacktrackMath.realIsCloser(eye, 0.6, 1.8, shown, new Vec3(3.5, 0, 0)));
        // moving closer: release
        assertTrue(BacktrackMath.realIsCloser(eye, 0.6, 1.8, shown, new Vec3(2.5, 0, 0)));
        // sideways by a hair: no change worth releasing for
        assertFalse(BacktrackMath.realIsCloser(eye, 0.6, 1.8, shown, new Vec3(3, 0, 0.001)));
    }
}
