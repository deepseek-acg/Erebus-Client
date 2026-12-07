package dev.erebus.client.module.combat.dtap;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when a blast is worth a totem, when a picked slot may be put back, and the slot setting's index. */
class TapMathTest {
    @Test
    void aBlastIsWorthATotemAtTheThresholdOrWhenItCouldKill() {
        assertFalse(TapMath.dangerous(0, 20, 8));       // nothing to protect from
        assertFalse(TapMath.dangerous(7.9f, 20, 8));    // below the threshold
        assertTrue(TapMath.dangerous(8, 20, 8));        // exactly the threshold
        assertTrue(TapMath.dangerous(12, 20, 8));       // above it
        assertTrue(TapMath.dangerous(3, 3, 8));         // below the threshold, but it would kill
        assertTrue(TapMath.dangerous(3, 2.5f, 8));      // absorption is part of the health
        assertTrue(TapMath.dangerous(1, 0, 8));         // no health left: any blast is lethal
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
