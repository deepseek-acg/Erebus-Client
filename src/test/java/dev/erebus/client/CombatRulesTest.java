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
    void onlyCombatModulesOfTheOtherSideAreRuledOut() {
        assertTrue(CombatRules.blocked(true, true, true, false));    // needs something newer than 1.8
        assertFalse(CombatRules.blocked(false, true, true, false));  // and runs on the modern side
        assertTrue(CombatRules.blocked(false, true, false, true));   // built for 1.8 fighting
        assertFalse(CombatRules.blocked(true, true, false, true));   // and runs on the legacy side
        assertFalse(CombatRules.blocked(true, true, false, false));  // made for both
        assertFalse(CombatRules.blocked(false, true, false, false));
        assertFalse(CombatRules.blocked(true, false, true, false));  // movement, render and the rest: always there
        assertFalse(CombatRules.blocked(false, false, false, true));
    }

    @Test
    void aSavedOnIsKeptOnlyForAModuleTheSideRulesOut() {
        assertTrue(CombatRules.keepOff(true, true));    // saved on and ruled out: kept for its own side
        assertFalse(CombatRules.keepOff(false, true));  // saved off: nothing to keep
        assertFalse(CombatRules.keepOff(true, false));  // the side has it: the saved on is applied now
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

    private static JsonObject merged(String velocity, String jumpReset) {
        JsonObject o = JsonParser.parseString("{\"Velocity\":" + velocity + ",\"Jump Reset\":" + jumpReset + "}")
                .getAsJsonObject();
        CombatRules.mergeJumpReset(o);
        assertFalse(o.has("Jump Reset"));
        return o.getAsJsonObject("Velocity");
    }

    @Test
    void aSavedJumpResetMovesIntoVelocity() {
        JsonObject v = merged("{\"enabled\":false,\"keybind\":-1,\"settings\":{\"chance\":100,\"horizontal\":20}}",
                "{\"enabled\":true,\"keybind\":71,\"settings\":{\"chance\":60,\"players_only\":false}}");
        assertTrue(v.get("enabled").getAsBoolean());
        assertEquals(71, v.get("keybind").getAsInt());
        JsonObject s = v.getAsJsonObject("settings");
        assertEquals(60, s.get("chance").getAsInt());
        assertFalse(s.get("players_only").getAsBoolean());
        assertEquals(20, s.get("horizontal").getAsInt());
    }

    @Test
    void aVelocityInUseKeepsWhatItHad() {
        JsonObject v = merged("{\"enabled\":true,\"keybind\":72,\"settings\":{\"chance\":80}}",
                "{\"enabled\":false,\"keybind\":71,\"settings\":{\"chance\":60,\"min_knockback\":0.3}}");
        assertTrue(v.get("enabled").getAsBoolean());
        assertEquals(72, v.get("keybind").getAsInt());
        assertEquals(80, v.getAsJsonObject("settings").get("chance").getAsInt());
        assertEquals(0.3, v.getAsJsonObject("settings").get("min_knockback").getAsDouble());
        // on Packet the chance was Velocity's own, even with Jump Reset on beside it
        v = merged("{\"enabled\":true,\"settings\":{\"mode\":\"Packet\",\"chance\":80}}",
                "{\"enabled\":true,\"settings\":{\"chance\":60}}");
        assertEquals(80, v.getAsJsonObject("settings").get("chance").getAsInt());
    }

    /** With no Velocity saved the entry is left: it loads as an older name of Velocity. Broken files change nothing. */
    @Test
    void aJumpResetOnItsOwnIsLeftToTheRename() {
        JsonObject o = JsonParser.parseString("{\"Jump Reset\":{\"enabled\":true}}").getAsJsonObject();
        CombatRules.mergeJumpReset(o);
        assertTrue(o.has("Jump Reset"));
        CombatRules.mergeJumpReset(null);
        CombatRules.mergeJumpReset(JsonParser.parseString("{\"Velocity\":3,\"Jump Reset\":[]}").getAsJsonObject());
    }
}
