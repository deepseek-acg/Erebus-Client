package dev.erebus.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: 1.8 mode's charge, which modules it rules out, and which saved on/off states it keeps for later. */
class CombatRulesTest {
    @Test
    void aOneEightClickIsFullyCharged() {
        assertEquals(0.24f, CombatRules.charge(false, 0.24f), 1e-6);
        assertEquals(0.9f, CombatRules.charge(false, 0.9f), 1e-6);
        assertEquals(1f, CombatRules.charge(true, 0.24f), 1e-6);
        assertEquals(1f, CombatRules.charge(true, 0f), 1e-6); // a click right after the last one is still full there
    }

    @Test
    void onlyModernModulesAreRuledOut() {
        assertTrue(CombatRules.blocked(true, true));
        assertFalse(CombatRules.blocked(false, true)); // normal play leaves every module alone
        assertFalse(CombatRules.blocked(true, false)); // a 1.8 server has nothing for this one either way
    }

    @Test
    void aSavedOnIsKeptOnlyForAModuleTheModeRulesOut() {
        assertTrue(CombatRules.keepOff(true, true, true));    // saved on and ruled out: kept for when 1.8 mode is off
        assertFalse(CombatRules.keepOff(true, false, true));  // saved off: nothing to keep
        assertFalse(CombatRules.keepOff(true, true, false));  // the mode leaves it alone
        assertFalse(CombatRules.keepOff(false, true, true));  // mode off: the saved on is applied now
    }

    @Test
    void aSuspendedOnIsSavedForLaterAndABorrowedOneIsNot() {
        assertTrue(CombatRules.savedOn(true, false, false));    // on, the player's own
        assertTrue(CombatRules.savedOn(false, true, false));    // 1.8 mode switched it off: the config keeps the on
        assertFalse(CombatRules.savedOn(false, false, false));  // off, and no mode is holding it
        assertFalse(CombatRules.savedOn(true, true, true));     // borrowed for a hit window: never the player's on
    }
}
