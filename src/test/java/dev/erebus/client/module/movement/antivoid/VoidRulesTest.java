package dev.erebus.client.module.movement.antivoid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VoidRulesTest {
    @Test
    void theDefaultKillHeightCountsOnlyInBedWars() {
        assertEquals(-1, VoidRules.killHeight(-1, -1, true, 64, -64));
        assertEquals(-128, VoidRules.killHeight(-1, -1, false, 64, -64));
        // a height of your own counts everywhere
        assertEquals(20, VoidRules.killHeight(20, -1, false, 64, -64));
        assertEquals(20, VoidRules.killHeight(20, -1, true, 64, -64));
    }

    @Test
    void theDefaultKillHeightDoesNotCountOnAMapBelowIt() {
        assertEquals(-128, VoidRules.killHeight(-1, -1, true, -30, -64));
        assertEquals(-1, VoidRules.killHeight(-1, -1, true, Double.POSITIVE_INFINITY, -64));
        assertEquals(20, VoidRules.killHeight(20, -1, true, 5, -64));
    }

    @Test
    void aJumpIsToldFromAStepAndAKnock() {
        assertTrue(VoidRules.jumped(0.3332, 0.42, 0.08));
        assertTrue(VoidRules.jumped(0.5292, 0.62, 0.08)); // Jump Boost II
        assertFalse(VoidRules.jumped(0.3136, 0.42, 0.08)); // a hit's 0.4
        assertFalse(VoidRules.jumped(-0.0784, 0.42, 0.08)); // a step off the edge
    }

    @Test
    void anOwnJumpIsNoFallUntilBelowItsTakeOff() {
        assertTrue(VoidRules.inOwnJump(true, 64.8, 64));
        assertTrue(VoidRules.inOwnJump(true, 64, 64));
        assertFalse(VoidRules.inOwnJump(true, 63.9, 64));
        assertFalse(VoidRules.inOwnJump(false, 64.8, 64));
    }
}
