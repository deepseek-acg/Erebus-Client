package dev.erebus.client.module.combat.dtap;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when a blast is worth a totem, when a picked slot may be put back, and the slot setting's index. */
class TapMathTest {
    @Test
    void aBlastIsWorthATotemAtTheThresholdOrWhenItCouldKill() {
        assertFalse(TapMath.dangerous(0, 20, 8, false));       // nothing to protect from
        assertFalse(TapMath.dangerous(7.9f, 20, 8, false));    // below the threshold
        assertTrue(TapMath.dangerous(8, 20, 8, false));        // exactly the threshold
        assertTrue(TapMath.dangerous(12, 20, 8, false));       // above it
        assertTrue(TapMath.dangerous(3, 3, 8, false));         // below the threshold, but it would kill
        assertTrue(TapMath.dangerous(3, 2.5f, 8, false));      // absorption is part of the health
        assertTrue(TapMath.dangerous(1, 0, 8, false));         // no health left: any blast is lethal
    }

    @Test
    void withAnOffhandTotemOnlyAPopCounts() {
        assertFalse(TapMath.dangerous(12, 20, 8, true));       // over the threshold, but it can't pop you
        assertFalse(TapMath.dangerous(18.9f, 20, 8, true));    // more than half a heart short
        assertTrue(TapMath.dangerous(19, 20, 8, true));        // within the margin: counted as a pop
        assertTrue(TapMath.dangerous(30, 20, 8, true));        // pops the hand's totem, the offhand's waits
        assertTrue(TapMath.dangerous(0.5f, 1, 8, true));       // just popped: one heart left, anything pops the next
        assertFalse(TapMath.dangerous(0, 1, 8, true));         // nothing to protect from
    }

    @Test
    void theCheapBoundMatchesTheRule() {
        assertEquals(8, TapMath.floor(20, 8, false));          // the threshold
        assertEquals(3, TapMath.floor(3, 8, false));           // or the health left, when lower
        assertEquals(19, TapMath.floor(20, 8, true));          // with an offhand totem: a pop
        assertEquals(0, TapMath.floor(0.5f, 8, true));
        for (float hp : new float[]{0.5f, 3, 12, 20, 36}) {
            for (boolean off : new boolean[]{false, true}) {
                float f = TapMath.floor(hp, 8, off);
                if (f > 0) assertTrue(TapMath.dangerous(f, hp, 8, off), "the floor itself counts");
                assertFalse(TapMath.dangerous(Math.max(0, f - 0.01f), hp, 8, off) && f > 0.01f, "under the floor never does");
            }
        }
    }

    @Test
    void aHitOpensTheFollowUpWhenOneMoreLikeItWouldPop() {
        assertFalse(TapMath.followUpOpens(0, 20));             // nothing taken
        assertFalse(TapMath.followUpOpens(4, 16));             // a light hit, plenty left
        assertFalse(TapMath.followUpOpens(8, 9.5f));           // one more leaves more than half a heart
        assertTrue(TapMath.followUpOpens(8, 9));               // one more pops (within the margin)
        assertTrue(TapMath.followUpOpens(12, 8));              // one more pops outright
        assertTrue(TapMath.followUpOpens(0.5f, 1));            // next to nothing left
        assertTrue(TapMath.FOLLOW_UP_TICKS > 10);              // past the end of the hurt time
    }

    @Test
    void onlyOurOwnSlotIsPutBack() {
        assertTrue(TapMath.mayRestore(2, 8, 8));        // still on the totem slot we picked
        assertFalse(TapMath.mayRestore(8, 8, 8));       // never "restore" to the slot we are on
        assertFalse(TapMath.mayRestore(2, 8, 3));       // the player or another module picked since
        assertFalse(TapMath.mayRestore(-1, 8, 8));      // nothing was picked (already holding a totem)
        assertFalse(TapMath.mayRestore(2, -1, 8));      // no totem slot recorded
    }

    @Test
    void theSlotSettingIsClampedToTheHotbar() {
        assertEquals(0, TapMath.hotbarIndex(1));
        assertEquals(8, TapMath.hotbarIndex(9));
        assertEquals(4, TapMath.hotbarIndex(5));
        assertEquals(0, TapMath.hotbarIndex(0));        // a hand-edited config
        assertEquals(8, TapMath.hotbarIndex(10));
        assertEquals(0, TapMath.hotbarIndex(-3));
    }
}
