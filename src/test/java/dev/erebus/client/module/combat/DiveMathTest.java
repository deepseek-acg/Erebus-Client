package dev.erebus.client.module.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void noTimeLeftIsNoHit() {
        assertNull(DiveMath.solve(new Vec3(0, 10, 0), new Vec3(0, -1, 0), 0, BOX, Vec3.ZERO,
                3, 1.6, -100, 1));
        assertNull(DiveMath.solve(new Vec3(0, 10, 0), new Vec3(0, -1, 0), 0, BOX, Vec3.ZERO,
                3, 1.6, -100, 0));
    }
}
