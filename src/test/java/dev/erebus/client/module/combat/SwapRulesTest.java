package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.SwapRules.Fail;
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

    @Test
    void theFailChanceIsExactDownToATenThousandthOfAPercent() {
        assertFalse(SwapRules.fails(0, 0)); // never, not even on the lowest roll there is
        assertTrue(SwapRules.fails(100, 0.999999999));
        assertTrue(SwapRules.fails(0.0001, 0.00000099));
        assertFalse(SwapRules.fails(0.0001, 0.00000101));
        int failed = 0;
        for (int i = 0; i < 1_000_000; i++) if (SwapRules.fails(0.0123, (i + 0.5) / 1_000_000)) failed++;
        assertEquals(123, failed);
    }

    @Test
    void everyPickedWayToFailIsAsLikely() {
        var ways = java.util.List.of(Fail.LATE, Fail.WRONG_SLOT);
        assertEquals(Fail.LATE, SwapRules.way(ways, 0));
        assertEquals(Fail.LATE, SwapRules.way(ways, 0.499));
        assertEquals(Fail.WRONG_SLOT, SwapRules.way(ways, 0.5));
        assertEquals(Fail.WRONG_SLOT, SwapRules.way(ways, 0.999999));
    }

    @Test
    void withNoWayPickedAnyOfThemHappens() {
        var seen = java.util.EnumSet.noneOf(Fail.class);
        for (int i = 0; i < 50; i++) seen.add(SwapRules.way(java.util.List.of(), i / 50.0));
        assertEquals(java.util.EnumSet.allOf(Fail.class), seen);
    }

    @Test
    void theWrongSlotIsTheOneBesideIt() {
        assertEquals(5, SwapRules.wrongSlot(4, 0, 0.9));
        assertEquals(3, SwapRules.wrongSlot(4, 0, 0.1));
        assertEquals(1, SwapRules.wrongSlot(0, 3, 0.1)); // no slot below the first
        assertEquals(7, SwapRules.wrongSlot(8, 3, 0.9)); // or past the last
        assertEquals(5, SwapRules.wrongSlot(4, 3, 0.1)); // the one in hand would be no swap at all
        assertEquals(-1, SwapRules.wrongSlot(0, 1, 0.1)); // nothing beside it but the one in hand
    }
}
