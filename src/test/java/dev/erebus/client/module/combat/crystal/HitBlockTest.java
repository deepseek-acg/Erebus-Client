package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when the hit's one free obsidian block may be used. */
class HitBlockTest {
    @Test
    void theHitBlockNeedsTheWindowAndTheTargetAndNothingInFlight() {
        // the follow-up crystal of a d-tap gets its own base: the window is what ends the offer, not the first break
        assertTrue(HitBlock.free(true, true, false, false));
        assertFalse(HitBlock.free(false, true, false, false), "outside the hit window");
        assertFalse(HitBlock.free(true, false, false, false), "a different opponent");
        assertFalse(HitBlock.free(true, true, true, false), "the hit's block is used up");
        assertFalse(HitBlock.free(true, true, false, true), "a free click is still waiting for the server");
    }
}
