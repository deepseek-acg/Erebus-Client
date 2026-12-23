package dev.erebus.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * The rules behind legacy mode, with no game state so they can be tested: what a click's charge is, which modules the
 * legacy (1.8) side rules out, which saved on/off states are kept for when it is off, how an old Auto Clicker
 * switch reads as a side, and how a saved Jump Reset becomes part of Velocity.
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

    /**
     * Folds a saved Jump Reset into the saved Velocity, whose Jump reset mode it became: on if either was on, with the
     * key of whichever had one. Where both were on Jump Reset did the jumping, so its settings are the ones kept, and
     * so they are where Velocity was off; a Velocity on Packet keeps its own chance. With no Velocity saved nothing is
     * done: the entry then loads as an older name of it.
     */
    public static void mergeJumpReset(JsonObject modules) {
        if (modules == null || !(modules.get("Jump Reset") instanceof JsonObject old)) return;
        String key = modules.get("Velocity") instanceof JsonObject ? "Velocity" : "Knockback";
        if (!(modules.get(key) instanceof JsonObject velocity)) return;
        modules.remove("Jump Reset");
        boolean wasOn = on(old), on = on(velocity);
        if (old.get("settings") instanceof JsonObject from) {
            JsonObject to = velocity.get("settings") instanceof JsonObject s ? s : new JsonObject();
            JsonElement mode = to.get("mode");
            boolean packet = mode != null && mode.isJsonPrimitive() && mode.getAsString().equals("Packet");
            boolean theirs = !on || wasOn && !packet;
            for (String id : new String[]{"chance", "delay", "players_only", "only_when_it_helps", "min_knockback"}) {
                if (from.has(id) && (theirs || !to.has(id))) to.add(id, from.get(id));
            }
            velocity.add("settings", to);
        }
        if (wasOn && !on) velocity.addProperty("enabled", true);
        JsonElement bind = old.get("keybind");
        if (unbound(velocity.get("keybind")) && !unbound(bind)) velocity.add("keybind", bind);
    }

    private static boolean on(JsonObject module) {
        JsonElement v = module.get("enabled");
        return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean() && v.getAsBoolean();
    }

    private static boolean unbound(JsonElement key) {
        return key == null || !key.isJsonPrimitive() || !key.getAsJsonPrimitive().isNumber() || key.getAsInt() == -1;
    }

    /** The charge a click gets: the whole of it on a server with no attack cooldown. */
    public static float charge(boolean legacy, float actual) {
        return legacy ? 1f : actual;
    }

    /**
     * Whether a module is ruled out right now: it is a <em>combat</em> module that belongs to the other side only.
     * Movement, render and the rest are never ruled out by the side.
     */
    public static boolean blocked(boolean legacy, boolean combat, boolean modernOnly, boolean legacyOnly) {
        return combat && (legacy ? modernOnly : legacyOnly);
    }

    /** Whether a saved on/off is kept for later instead of applied now: it is on, and the side rules the module out. */
    public static boolean keepOff(boolean savedOn, boolean blocked) {
        return savedOn && blocked;
    }

    /**
     * Whether the config saves a module as on: the player's own state. A side switching it off keeps the on it had, and
     * a module another one only borrowed for a moment doesn't become the player's on.
     */
    public static boolean savedOn(boolean enabled, boolean suspended, boolean lent) {
        return (enabled || suspended) && !lent;
    }
}
