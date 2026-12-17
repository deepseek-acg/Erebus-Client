package dev.erebus.client.module.combat.cpvptweaks;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: CPvP Tweaks' trigger conditions, shulker choice and least-used hotbar slot. */
class CPvPMathTest {
    @Test
    void lowSuppliesChecksTotemsAndHealing() {
        assertFalse(CPvPMath.lowSupplies(2, 2, 2, 2));
        assertTrue(CPvPMath.lowSupplies(1, 2, 2, 2));
        assertTrue(CPvPMath.lowSupplies(2, 1, 2, 2));
        assertFalse(CPvPMath.lowSupplies(0, 0, 0, 0)); // both checks off
        assertTrue(CPvPMath.lowSupplies(0, 5, 1, 0));  // healing check off: totems only
        assertTrue(CPvPMath.lowSupplies(5, 0, 0, 1));  // totems check off: healing only
        assertFalse(CPvPMath.lowSupplies(5, 0, 1, 0)); // 5 totems is not below 1
    }

    @Test
    void regearNeedsEveryCondition() {
        assertTrue(CPvPMath.regearTriggered(true, true, true, 1, 1, 2, 2));
        assertFalse(CPvPMath.regearTriggered(false, true, true, 1, 1, 2, 2)); // not in a fight
        assertFalse(CPvPMath.regearTriggered(true, false, true, 1, 1, 2, 2)); // not on fire
        assertFalse(CPvPMath.regearTriggered(true, true, false, 1, 1, 2, 2)); // no shulker
        assertFalse(CPvPMath.regearTriggered(true, true, true, 2, 2, 2, 2));  // supplies fine
    }

    @Test
    void turtleMasterNeedsLowTotemsAPotionAndNoEffect() {
        assertTrue(CPvPMath.turtleTriggered(true, 0, 1, false));
        assertTrue(CPvPMath.turtleTriggered(true, 1, 2, false));
        assertFalse(CPvPMath.turtleTriggered(false, 0, 1, false)); // no potion
        assertFalse(CPvPMath.turtleTriggered(true, 1, 1, false));  // not below
        assertFalse(CPvPMath.turtleTriggered(true, 0, 1, true));   // already active
        assertFalse(CPvPMath.turtleTriggered(true, 0, 0, false));  // off
    }

    @Test
    void regearShulkerNeedsNameOrGear() {
        assertTrue(CPvPMath.regearShulker(true, false));
        assertTrue(CPvPMath.regearShulker(false, true));
        assertFalse(CPvPMath.regearShulker(false, false));
    }

    @Test
    void leastUsedSlotPicksMinimumAndLastOnTie() {
        assertEquals(8, CPvPMath.leastUsedSlot(new int[]{0, 0, 0, 0, 0, 0, 0, 0, 0}));
        assertEquals(5, CPvPMath.leastUsedSlot(new int[]{5, 2, 3, 2, 4, 2, 3, 6, 7}));
        assertEquals(3, CPvPMath.leastUsedSlot(new int[]{5, 2, 3, 1, 4, 2, 3, 6, 7}));
        assertEquals(-1, CPvPMath.leastUsedSlot(new int[0]));
        assertEquals(-1, CPvPMath.leastUsedSlot(null));
    }

    @Test
    void regearNameMatchesGearOrRegear() {
        assertTrue(CPvPMath.regearName("Regear"));
        assertTrue(CPvPMath.regearName("My REGEAR shulker"));
        assertTrue(CPvPMath.regearName("gear box"));
        assertFalse(CPvPMath.regearName("blocks"));
        assertFalse(CPvPMath.regearName(null));
    }

    @Test
    void chooseShulkerPrefersNamedThenFullest() {
        int[] contents = {0, 3, 4, 1, 2};
        boolean[] named = {false, false, false, true, false};
        assertEquals(3, CPvPMath.chooseShulker(contents, named)); // named beats fuller unnamed
        assertEquals(-1, CPvPMath.chooseShulker(new int[]{0, 0}, new boolean[]{false, false}));
        assertEquals(2, CPvPMath.chooseShulker(new int[]{0, 4, 7, 7}, new boolean[]{false, false, true, true})); // tie keeps earlier
        assertEquals(-1, CPvPMath.chooseShulker(new int[]{1, 2}, new boolean[]{true})); // mismatched arrays
    }
}
