package dev.erebus.client.module.combat.legacy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when Sword Block's sword is up. */
class BlockPlanTest {
    @Test
    void comesDownATickBeforeTheHitThatCounts() {
        assertTrue(BlockPlan.up(true, 0, true, 5));
        assertTrue(BlockPlan.up(true, 0, true, 2));
        assertFalse(BlockPlan.up(true, 0, true, 1)); // the game drops a click made while the sword is up
        assertFalse(BlockPlan.up(true, 0, true, 0));
    }

    @Test
    void staysUpWhileYouHoldItWithNobodyToHit() {
        assertTrue(BlockPlan.up(true, 0, false, 0));
        assertFalse(BlockPlan.up(false, 0, false, 0));
    }

    @Test
    void aBlockAfterAHitLastsItsTicks() {
        assertTrue(BlockPlan.up(false, 3, true, 8));
        assertFalse(BlockPlan.up(false, 0, true, 7));
        assertFalse(BlockPlan.up(false, 6, true, 1)); // the next hit comes first
    }
}
