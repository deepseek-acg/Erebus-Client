package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: a spear's full bar, and the lunge's own conditions. */
class SwapRulesTest {
    @Test
    void aSpearNeedsTheWholeBar() {
        assertTrue(SwapRules.charged(1, 1));
        assertFalse(SwapRules.charged(0.999999, 1));
        // the HUD's half-tick value shows 12.5/12.5 as 1.0 a half tick early; the game's check sees 12/12.5 = 0.96
        assertFalse(SwapRules.charged(0.96, 1));
        assertFalse(SwapRules.charged(0, 1));
    }

    @Test
    void anItemWithoutAMinimumSwapsAtAnyCharge() {
        assertTrue(SwapRules.charged(0, 0)); // a mace
        assertTrue(SwapRules.charged(0.4, 0));
    }

    @Test
    void theHighestLevelIsPicked() {
        assertEquals(-1, SwapRules.best(new int[9]));
        assertEquals(3, SwapRules.best(new int[]{0, 1, 0, 4, 4, 0, 2, 0, 0})); // the first of equal ones
        assertEquals(8, SwapRules.best(new int[]{0, 0, 0, 0, 0, 0, 0, 0, 1}));
    }

    @Test
    void onlyAPlayerClickCounts() {
        assertTrue(SwapRules.playerClicked(2, 1));
        assertTrue(SwapRules.playerClicked(1, 0));
        assertFalse(SwapRules.playerClicked(1, 1)); // a macro's click alone
        assertFalse(SwapRules.playerClicked(0, 0));
        assertFalse(SwapRules.playerClicked(0, 1)); // never a negative count
    }

    @Test
    void theLungeNeedsDryLandAndNoVehicle() {
        assertTrue(SwapRules.lungeReady(false, false, false));
        assertFalse(SwapRules.lungeReady(true, false, false));  // riding
        assertFalse(SwapRules.lungeReady(false, true, false));  // gliding
        assertFalse(SwapRules.lungeReady(false, false, true));  // in water
    }

    @Test
    void theBlockingReasonIsNamed() {
        assertNull(SwapRules.lungeBlock(false, false, false));
        assertEquals("riding", SwapRules.lungeBlock(true, false, false));
        assertEquals("gliding", SwapRules.lungeBlock(false, true, false));
        assertEquals("in water", SwapRules.lungeBlock(false, false, true));
        assertEquals("riding", SwapRules.lungeBlock(true, true, true)); // the first thing to fix is named
    }
}
