package dev.erebus.client.module.movement;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Block Clutch settings saved by an older version, rewritten to the current ones before they are read.
 *
 * <p>0.9.37 replaced <b>Edge guard</b> (seconds after a catch, 0 for off) with <b>Bridge guard</b> (Always, After
 * catches, Off). <b>Max blocks</b> rose from 4 to 6 since then: a 4 in a config without Bridge guard is the old default,
 * not a choice. A config that already has Bridge guard was saved by 0.9.37 or later, and its values are left alone.
 *
 * <p>Pure, so the mapping can be tested without the game.
 */
final class ClutchSettings {
    private ClutchSettings() {
    }

    /** Rewrites {@code settings} in place, as saved by a version before the bridge guard. */
    static void migrate(JsonObject settings) {
        if (settings.has("bridge_guard")) return; // saved after the rename: every choice in it is the player's
        if (settings.has("edge_guard")) {
            int seconds = number(settings, "edge_guard", 0);
            // 0 was off, so keep it off; any other was how long the guard lasted after a catch
            settings.addProperty("bridge_guard", seconds <= 0 ? "Off" : "After catches");
            settings.addProperty("guard_for", seconds <= 0 ? 3 : Math.min(10, seconds));
        }
        if (number(settings, "max_blocks", 1) == 4) settings.addProperty("max_blocks", 6);
    }

    private static int number(JsonObject o, String key, int fallback) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : fallback;
    }
}
