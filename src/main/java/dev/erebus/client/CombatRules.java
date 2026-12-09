package dev.erebus.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * The rules behind legacy mode, with no game state so they can be tested: what a click's charge is, which modules the
 * legacy (1.8) side rules out, which saved on/off states are kept for when it is off, and how an old Auto Clicker
 * switch reads as a side.
 */
public final class CombatRules {
    private CombatRules() {
    }

    /**
     * The Auto Clicker "1.8 mode" switch an old config or shared settings saved, so the side takes it over: true when
     * that switch was on. Its setting id was the sanitised name, {@code 1_8_mode}; a hand-written file may use the name
     * itself. A malformed or missing part is simply off.
     */
    public static boolean oldLegacySwitch(JsonObject modules) {
        if (modules == null) return false;
        JsonElement module = modules.get("Auto Clicker");
        if (module == null || !module.isJsonObject()) return false;
        JsonElement raw = module.getAsJsonObject().get("settings");
        if (raw == null || !raw.isJsonObject()) return false;
        JsonObject settings = raw.getAsJsonObject();
        for (String key : new String[]{"1_8_mode", "1.8 mode"}) {
            JsonElement v = settings.get(key);
            if (v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean() && v.getAsBoolean()) return true;
        }
        return false;
    }

    /** The charge a click gets: the whole of it on a server with no attack cooldown. */
    public static float charge(boolean legacy, float actual) {
        return legacy ? 1f : actual;
    }

    /**
     * Whether a module is ruled out right now: the legacy side is on, and it is a <em>combat</em> module that needs
     * something a 1.8 server doesn't have. Movement, render and the rest are never ruled out by the side.
     */
    public static boolean blocked(boolean legacy, boolean combat, boolean modernOnly) {
        return legacy && combat && modernOnly;
    }

    /** Whether a saved on/off is kept for later instead of applied now: it is on, and the side rules the module out. */
    public static boolean keepOff(boolean legacy, boolean savedOn, boolean combat, boolean modernOnly) {
        return savedOn && blocked(legacy, combat, modernOnly);
    }

    /**
     * Whether the config saves a module as on: the player's own state. A side switching it off keeps the on it had, and
     * a module another one only borrowed for a moment doesn't become the player's on.
     */
    public static boolean savedOn(boolean enabled, boolean suspended, boolean lent) {
        return (enabled || suspended) && !lent;
    }
}
