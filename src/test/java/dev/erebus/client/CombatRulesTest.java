package dev.erebus.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: legacy mode's charge, which modules its 1.8 side rules out, and which saved on/off states it keeps for later. */
class CombatRulesTest {
    @Test
    void aLegacyClickIsFullyCharged() {
        assertEquals(0.24f, CombatRules.charge(false, 0.24f), 1e-6);
        assertEquals(0.9f, CombatRules.charge(false, 0.9f), 1e-6);
        assertEquals(1f, CombatRules.charge(true, 0.24f), 1e-6);
        assertEquals(1f, CombatRules.charge(true, 0f), 1e-6); // a click right after the last one is still full there
    }

    @Test
    void onlyModernCombatModulesAreRuledOut() {
        assertTrue(CombatRules.blocked(true, true, true));    // a combat module that needs something newer
        assertFalse(CombatRules.blocked(false, true, true));  // modern side: every module is left alone
        assertFalse(CombatRules.blocked(true, true, false));  // a 1.8 server has nothing for this one either way
        assertFalse(CombatRules.blocked(true, false, true));  // movement, render and the rest: the same on both sides
    }

    @Test
    void aSavedOnIsKeptOnlyForACombatModuleTheSideRulesOut() {
        assertTrue(CombatRules.keepOff(true, true, true, true));    // saved on and ruled out: kept for the modern side
        assertFalse(CombatRules.keepOff(true, false, true, true));  // saved off: nothing to keep
        assertFalse(CombatRules.keepOff(true, true, true, false));  // the side leaves it alone
        assertFalse(CombatRules.keepOff(true, true, false, true));  // not a combat module: never kept off
        assertFalse(CombatRules.keepOff(false, true, true, true));  // modern side: the saved on is applied now
    }

    @Test
    void readsTheOldAutoClickerSwitchAsASide() {
        // a real config saved the setting under its sanitised id; a hand-written one may use the name
        assertTrue(CombatRules.oldLegacySwitch(module("{\"1_8_mode\":true}")));
        assertTrue(CombatRules.oldLegacySwitch(module("{\"1.8 mode\":true}")));
        assertFalse(CombatRules.oldLegacySwitch(module("{\"1_8_mode\":false}"))); // it was on the modern side
        assertFalse(CombatRules.oldLegacySwitch(module("{\"1_8_mode\":\"yes\"}"))); // not a switch: don't guess
        assertFalse(CombatRules.oldLegacySwitch(JsonParser.parseString("{\"Auto Clicker\":{\"settings\":\"x\"}}").getAsJsonObject()));
        assertFalse(CombatRules.oldLegacySwitch(JsonParser.parseString("{\"Other\":{}}").getAsJsonObject()));
        assertFalse(CombatRules.oldLegacySwitch(null));
    }

    private static JsonObject module(String settings) {
        return JsonParser.parseString("{\"Auto Clicker\":{\"settings\":" + settings + "}}").getAsJsonObject();
    }

    @Test
    void aSuspendedOnIsSavedForLaterAndABorrowedOneIsNot() {
        assertTrue(CombatRules.savedOn(true, false, false));    // on, the player's own
        assertTrue(CombatRules.savedOn(false, true, false));    // legacy mode switched it off: the config keeps the on
        assertFalse(CombatRules.savedOn(false, false, false));  // off, and no side is holding it
        assertFalse(CombatRules.savedOn(true, true, true));     // borrowed for a hit window: never the player's on
    }
}
