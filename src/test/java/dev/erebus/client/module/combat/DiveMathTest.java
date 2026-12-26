package dev.erebus.client.module.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the fall that follows an elytra glide and when a smash could land in it. */
class DiveMathTest {
    /** A player-sized hitbox standing on the ground at the origin. */
    private static final AABB BOX = new AABB(-0.5, 0, -0.5, 0.5, 2, 0.5);

    @Test
    void aTickOfFallingAppliesGravityThenBothDrags() {
        Vec3 v = DiveMath.step(new Vec3(0.1, -0.5, -0.2));
        assertEquals(0.091, v.x, 1e-9);
        assertEquals(-0.5684, v.y, 1e-9); // (-0.5 - 0.08) * 0.98
        assertEquals(-0.182, v.z, 1e-9);
    }

    @Test
    void theFallGrowsOnlyWhileDescending() {
        assertEquals(2.5, DiveMath.fallAfter(2, new Vec3(0, -0.5, 0)), 1e-9);
        assertEquals(2, DiveMath.fallAfter(2, new Vec3(0, 0.3, 0)), 1e-9); // thrown up: no fall added
        assertEquals(2, DiveMath.fallAfter(2, new Vec3(1, 0, 1)), 1e-9);
    }

    @Test
    void aDropOntoSomeoneBelowBecomesAbleToSmash() {
        DiveMath.Hit hit = DiveMath.solve(new Vec3(0, 10, 0), new Vec3(0, -1, 0), 0, BOX, Vec3.ZERO,
                3, 1.6, -100, 40);
        assertNotNull(hit);
        assertTrue(hit.ticks() >= 1);
        assertTrue(hit.fall() > 1.6);
        assertTrue(hit.distance() <= 3);
    }

    @Test
    void aTargetAboveAndOutOfReachIsNeverHit() {
        AABB above = new AABB(-0.5, 20, -0.5, 0.5, 22, 0.5);
        assertNull(DiveMath.solve(new Vec3(0, 10, 0), new Vec3(0, -1, 0), 0, above, Vec3.ZERO,
                3, 1.6, -100, 40));
    }

    @Test
    void theGroundEndsTheDiveBeforeTheHit() {
        // five blocks under the eye the floor is met first, while the box is still out of reach
        assertNull(DiveMath.solve(new Vec3(0, 10, 0), new Vec3(0, -1, 0), 0, BOX, Vec3.ZERO,
                3, 1.6, 5, 40));
    }

    @Test
    void aLongerBankedFallSmashesSooner() {
        AABB column = new AABB(-1, -60, -1, 1, 12, 1); // the eye stays inside it: only the fall holds the smash back
        DiveMath.Hit slow = DiveMath.solve(new Vec3(0, 10, 0), new Vec3(0, -1, 0), 0, column, Vec3.ZERO,
                3, 10, -100, 60);
        DiveMath.Hit banked = DiveMath.solve(new Vec3(0, 10, 0), new Vec3(0, -1, 0), 8, column, Vec3.ZERO,
                3, 10, -100, 60);
        assertNotNull(slow);
        assertNotNull(banked);
        assertTrue(banked.ticks() < slow.ticks());
    }

    @Test
    void reachDecidesWhetherTheHitCounts() {
        AABB toTheSide = new AABB(5.5, 0, -0.5, 6.5, 2, 0.5);
        assertNull(DiveMath.solve(new Vec3(0, 10, 0), Vec3.ZERO, 10, toTheSide, null,
                9, 1.6, -100, 1));
        DiveMath.Hit hit = DiveMath.solve(new Vec3(0, 10, 0), Vec3.ZERO, 10, toTheSide, null,
                10, 1.6, -100, 1);
        assertNotNull(hit);
        assertEquals(1, hit.ticks());
        assertEquals(9.9216, hit.eye().y, 1e-9); // where the eye is on the hit: one tick of gravity and drag down
        assertEquals(toTheSide, hit.box()); // a target that isn't moving is where it was
    }

    @Test
    void theTicksStillSpentGlidingPushTheHitBack() {
        // a shallow glide banks nothing until it ends (the game clamps it), and the eye keeps flying meanwhile
        AABB column = new AABB(-1, -60, -1, 1, 12, 1);
        Vec3 slowGlide = new Vec3(0, -0.3, 0);
        DiveMath.Hit free = DiveMath.solve(new Vec3(0, 10, 0), slowGlide, 0, column, Vec3.ZERO, 3, 1.6, -100, 60);
        DiveMath.Hit lagged = DiveMath.solve(new Vec3(0, 10, 0), slowGlide, 0, column, Vec3.ZERO, 3, 1.6, -100, 60, 2);
        assertNotNull(free);
        assertNotNull(lagged);
        assertEquals(4, free.ticks());
        assertEquals(5, lagged.ticks()); // two of the ticks were still gliding, so the fall starts two ticks later
    }

    @Test
    void aTickStillGlidingIsNeverTheHit() {
        // within reach from the first tick and with plenty of fall banked, but the wings are still on for three ticks
        AABB column = new AABB(-1, -60, -1, 1, 12, 1);
        DiveMath.Hit hit = DiveMath.solve(new Vec3(0, 10, 0), new Vec3(0, -1, 0), 10, column, Vec3.ZERO,
                3, 1.6, -100, 60, 3);
        assertNotNull(hit);
        assertEquals(4, hit.ticks());
    }

    @Test
    void aRocketPullsTheVelocityTowardOneAndAHalfAlongTheLook() {
        Vec3 look = new Vec3(0, -1, 0);
        Vec3 v = DiveMath.rocket(Vec3.ZERO, look);
        assertEquals(-0.85, v.y, 1e-9); // -0.1 + (-1.5 - 0) * 0.5
        for (int i = 0; i < 40; i++) v = DiveMath.rocket(v, look);
        assertEquals(-1.7, v.y, 1e-6); // settles where the pull and the tenth balance: 0.5 v = 0.1 l + 0.75 l
        assertEquals(0, v.x, 1e-9);
    }

    @Test
    void aBurningRocketBringsADiveInSooner() {
        // a slow, level glide toward someone ahead and below: the rocket covers the gap before the wings come off
        AABB ahead = new AABB(9.5, 0, -0.5, 10.5, 2, 0.5);
        Vec3 look = new Vec3(1, -1, 0).normalize();
        Vec3 eye = new Vec3(0, 8, 0);
        DiveMath.Hit coasting = DiveMath.solve(eye, new Vec3(0.3, 0, 0), 0, ahead, Vec3.ZERO, 3, 1.6, -100, 60, 4);
        DiveMath.Hit boosted = DiveMath.solve(eye, new Vec3(0.3, 0, 0), 0, ahead, Vec3.ZERO, 3, 1.6, -100, 60, 4, look);
        assertNotNull(boosted);
        assertTrue(coasting == null || boosted.ticks() < coasting.ticks());
    }

    @Test
    void anOrdinaryJumpBesideSomeoneIsNoSmash() {
        // standing on the ground (feet at 0, eye at 1.62) and jumping next to a target: the floor is the eye height
        // above the ground, so the landing ends the fall long before 1.5 blocks bank
        AABB beside = new AABB(1, 0, -0.5, 2, 1.8, 0.5);
        assertNull(DiveMath.solve(new Vec3(0, 1.62, 0), new Vec3(0, 0.42, 0), 0, beside, Vec3.ZERO,
                3, 1.51, 1.62, 40));
    }

    @Test
    void noTimeLeftIsNoHit() {
        assertNull(DiveMath.solve(new Vec3(0, 10, 0), new Vec3(0, -1, 0), 0, BOX, Vec3.ZERO,
                3, 1.6, -100, 1));
        assertNull(DiveMath.solve(new Vec3(0, 10, 0), new Vec3(0, -1, 0), 0, BOX, Vec3.ZERO,
                3, 1.6, -100, 0));
    }

    @Test
    void anAirborneTargetFallsAndKeepsItsSidewaysSpeed() {
        Vec3 v = DiveMath.targetStep(new Vec3(0.2, 0.42, -0.1));
        assertEquals(0.2, v.x, 1e-9);
        assertEquals((0.42 - 0.08) * 0.98, v.y, 1e-9);
        assertEquals(-0.1, v.z, 1e-9);
    }

    @Test
    void aTargetComingDownLandsInsteadOfFallingThroughTheFloor() {
        // they fall fast towards the ground at y 0 while the drop starts slowly 14 blocks up: carried on in a straight
        // line they drop away for ever, but they land and the drop comes down onto them
        AABB falling = BOX.move(0, 6, 1);
        Vec3 down = new Vec3(0, -1.2, 0);
        assertNull(DiveMath.solve(new Vec3(0, 16, 0), new Vec3(0, -0.2, 0), 2, falling, down, 3, 1.6, 1.62, 12));
        DiveMath.Hit hit = DiveMath.solve(new Vec3(0, 16, 0), new Vec3(0, -0.2, 0), 2, falling, down, 3, 1.6, 1.62, 40,
                0, null, 0);
        assertNotNull(hit);
        assertEquals(0, hit.box().minY, 1e-9); // on the ground by then
    }

    @Test
    void aTargetKnockedUpComesBackDown() {
        // knocked up under the drop: carried on, they would keep rising into the eye; really they turn and fall
        AABB lifted = BOX.move(0, 1, 1);
        Vec3 up = new Vec3(0, 0.6, 0);
        DiveMath.Hit straight = DiveMath.solve(new Vec3(0, 14, 0), new Vec3(0, -0.5, 0), 3, lifted, up, 3, 1.6, 1.62, 40);
        DiveMath.Hit falls = DiveMath.solve(new Vec3(0, 14, 0), new Vec3(0, -0.5, 0), 3, lifted, up, 3, 1.6, 1.62, 40,
                0, null, 0);
        assertNotNull(straight);
        assertNotNull(falls);
        assertTrue(falls.ticks() > straight.ticks()); // they don't come up to meet the drop: it reaches them later
    }

    @Test
    void theKeysYouHoldCarryYouOverThem() {
        // 12 up and 2.4 short of them, walking on: with drag alone the fall ends before them, with the key it passes
        // them
        Vec3 eye = new Vec3(0, 13.6, -2.4);
        AABB box = new AABB(-0.3, 0, -0.3, 0.3, 1.95, 0.3);
        Vec3 v = new Vec3(0, 0, 0.18);
        DiveMath.Hit idle = DiveMath.solve(eye, v, 0, box, Vec3.ZERO, 3, 1.6, 1.62, 40, 0, null, Double.NaN);
        DiveMath.Hit walking = DiveMath.solve(eye, v, 0, box, Vec3.ZERO, 3, 1.6, 1.62, 40, 0, null, Double.NaN,
                DiveMath.airPush(1, 0, 0, false));
        assertTrue(idle.eye().z < 0);
        assertTrue(walking.eye().z > 0);
    }

    @Test
    void theKeysPushAlongYourView() {
        Vec3 forward = DiveMath.airPush(1, 0, 90, false);
        assertEquals(-0.0196, forward.x, 1e-9);
        assertEquals(0, forward.z, 1e-9);
        assertEquals(0.0196, DiveMath.airPush(0, 1, 0, false).x, 1e-9);
        assertEquals(0.0196, DiveMath.airPush(1, -1, 25, false).length(), 1e-9); // a diagonal is no faster
        assertEquals(Vec3.ZERO, DiveMath.airPush(0, 0, 0, true));
    }

    @Test
    void theFastMoveIntoWaterIsNoSmash() {
        // a block or more down this tick: the cast ahead finds the water, so the fall is reset before you touch it
        assertTrue(DiveMath.resetsNext(-59.25, new Vec3(0, -1.31, 0), -60.11));
        assertFalse(DiveMath.resetsNext(-58.81, new Vec3(0, -1.26, 0), -60.11), "the water is two moves away");
        // slower than a block a tick there is no cast: only touching it resets the fall
        assertFalse(DiveMath.resetsNext(-59.25, new Vec3(0, -0.9, 0), -60.11));
        assertTrue(DiveMath.resetsNext(-60.2, new Vec3(0, -0.9, 0), -60.11));
        assertFalse(DiveMath.resetsNext(-59.25, new Vec3(0, -1.31, 0), Double.NaN));
    }

    @Test
    void aSmashOnSomeoneStandingInWaterComesBeforeTheWater() {
        // someone standing in a block of water (its top at -60.11), you falling a block a tick from above
        AABB inWater = new AABB(0.2, -61, 0.2, 0.8, -59.2, 0.8);
        double floor = -61 + 1.62, reset = -60.11 + 1.62;
        Vec3 v = new Vec3(0, -1, 0);
        // 2.4 blocks to the side, they only come into reach once the server has reset the fall: no smash at all
        Vec3 side = new Vec3(0.5 - 2.4, -54 + 1.62, 0.5);
        assertNotNull(DiveMath.solve(side, v, 6, inWater, Vec3.ZERO, 3, 1.61, floor, 12, 0, null, Double.NaN,
                Vec3.ZERO), "without the water, a hit is projected");
        assertNull(DiveMath.solve(side, v, 6, inWater, Vec3.ZERO, 3, 1.61, floor, 12, 0, null, Double.NaN,
                Vec3.ZERO, reset));
        // a block to the side, they are in reach while the fall still counts: the same hit
        Vec3 near = new Vec3(0.5 - 1, -54 + 1.62, 0.5);
        DiveMath.Hit hit = DiveMath.solve(near, v, 6, inWater, Vec3.ZERO, 3, 1.61, floor, 12, 0, null, Double.NaN,
                Vec3.ZERO, reset);
        assertNotNull(hit);
        assertEquals(4, hit.ticks());
    }

    @Test
    void waterUnderTheStartDoesNotEndAFallThatCarriesYouOverDryLand() {
        // a fast dive from over a pond (x below -2, its surface at y 1.5) onto someone low on the bank at x 0
        AABB onBank = new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3);
        Vec3 eye = new Vec3(-6, 8 + 1.62, 0);
        Vec3 v = new Vec3(1, -0.6, 0);
        DiveMath.Resets pond = (at, next) -> at.x < -2 && at.y - 1.62 + Math.min(0, next.y) <= 1.5;
        DiveMath.Hit overBank = DiveMath.solve(eye, v, 6, onBank, Vec3.ZERO, 3, 1.61, 1.62, 20, 0, null,
                Double.NaN, Vec3.ZERO, pond);
        assertNotNull(overBank, "the pond is behind you by the time you reach them");
        assertTrue(overBank.eye().x >= -2);
        // the same water taken as under the whole fall threw that hit away
        assertNull(DiveMath.solve(eye, v, 6, onBank, Vec3.ZERO, 3, 1.61, 1.62, 20, 0, null, Double.NaN,
                Vec3.ZERO, DiveMath.Resets.below(1.5 + 1.62)));
        assertNull(DiveMath.solve(eye, v, 6, onBank, Vec3.ZERO, 3, 1.61, 1.62, 20, 0, null, Double.NaN,
                Vec3.ZERO, (at, next) -> true), "reset everywhere: no smash at all");
    }
}
