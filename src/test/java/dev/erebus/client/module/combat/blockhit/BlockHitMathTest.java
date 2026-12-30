package dev.erebus.client.module.combat.blockhit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockHitMathTest {
    @Test
    void chanceRollsAtTheEdges() {
        assertFalse(BlockHitMath.roll(0, 0));
        assertFalse(BlockHitMath.roll(0, 0.999));
        assertTrue(BlockHitMath.roll(100, 0));
        assertTrue(BlockHitMath.roll(100, 0.999));
    }

    @Test
    void chanceUsesTheWholePercent() {
        assertFalse(BlockHitMath.roll(50, 0.5));
        assertTrue(BlockHitMath.roll(50, 0.499));
        assertTrue(BlockHitMath.roll(50.1, 0.5));
        assertFalse(BlockHitMath.roll(50, 0.5001));
    }

    @Test
    void holdIsAtLeastTwoTicks() {
        assertEquals(2, BlockHitMath.holdTicks(0));
        assertEquals(2, BlockHitMath.holdTicks(50));
        assertEquals(2, BlockHitMath.holdTicks(100));
        assertEquals(3, BlockHitMath.holdTicks(101));
        assertEquals(10, BlockHitMath.holdTicks(10_000));
    }

    @Test
    void predictLeadCountsPingOnlyWhenAsked() {
        assertEquals(3, BlockHitMath.predictLeadTicks(50, 100, true));
        assertEquals(1, BlockHitMath.predictLeadTicks(50, 100, false));
        assertEquals(0, BlockHitMath.predictLeadTicks(0, 0, true));
        assertEquals(0, BlockHitMath.predictLeadTicks(-50, -100, true));
        assertEquals(20, BlockHitMath.predictLeadTicks(10_000, 10_000, true));
    }

    @Test
    void predictLeadAddsTheShieldRaiseTimeOnModern() {
        assertEquals(6, BlockHitMath.predictLeadTicks(50, 0, false, BlockHitMath.SHIELD_RAISE_TICKS));
        assertEquals(8, BlockHitMath.predictLeadTicks(50, 100, true, BlockHitMath.SHIELD_RAISE_TICKS));
        assertEquals(3, BlockHitMath.predictLeadTicks(50, 100, true, 0));
        assertEquals(20, BlockHitMath.predictLeadTicks(10_000, 0, false, BlockHitMath.SHIELD_RAISE_TICKS));
    }

    @Test
    void lagIsClampedToTheSetting() {
        assertEquals(50_000_000L, BlockHitMath.lagNanos(50));
        assertEquals(0L, BlockHitMath.lagNanos(-10));
        assertEquals(500_000_000L, BlockHitMath.lagNanos(600));
        assertEquals(10_000_000L, BlockHitMath.lagNanos(10.4));
    }

    @Test
    void lagIsDueAtOrAfterItsReleaseTime() {
        assertFalse(BlockHitMath.lagDue(1_000L, 999L));
        assertTrue(BlockHitMath.lagDue(1_000L, 1_000L));
        assertTrue(BlockHitMath.lagDue(1_000L, 1_001L));
    }

    @Test
    void attackReadyTicksFollowTheBar() {
        assertEquals(5, BlockHitMath.ticksUntilReady(0.5, 10));
        assertEquals(0, BlockHitMath.ticksUntilReady(1, 10));
        assertEquals(0, BlockHitMath.ticksUntilReady(1.5, 10));
        assertEquals(0, BlockHitMath.ticksUntilReady(0.5, 0));
        assertEquals(100, BlockHitMath.ticksUntilReady(0, 1_000));
    }

    @Test
    void facingUsesTheCone() {
        assertTrue(BlockHitMath.facing(0, 60));
        assertTrue(BlockHitMath.facing(60, 60));
        assertFalse(BlockHitMath.facing(60.1, 60));
        assertFalse(BlockHitMath.facing(Double.NaN, 60));
    }

    @Test
    void theShieldMakesWayForYourChargedHit() {
        assertTrue(BlockHitMath.makesWay(true, 1, 20, 0));
        assertFalse(BlockHitMath.makesWay(false, 1, 20, 0));   // not attacking, or nobody under the crosshair
        assertFalse(BlockHitMath.makesWay(true, 0.9, 20, 0));  // your weapon still charges: keep blocking
        assertFalse(BlockHitMath.makesWay(true, 1, 20, 21));   // it just came down for a hit that never came
        assertTrue(BlockHitMath.makesWay(true, 1, 21, 21));
    }
}
