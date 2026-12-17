package dev.erebus.client.module.combat.silentaura;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Silent Aura settings saved by an older version, rewritten to the current ones before they are read.
 *
 * <p>Its aim became Aim Assist's pull: <b>Aim speed</b> (1 to 10) gave way to <b>Speed cap</b> and the rest of Aim
 * Assist's speed settings, and <b>Target area</b> (Center, Closest) to <b>Aim at</b>. A chosen Aim speed keeps its
 * place relative to the old default of 7, which becomes the new default cap. A config that already has Speed cap was
 * saved after the change, and is left alone.
 *
 * <p>Its clicking then became Trigger Bot's and Auto Clicker's, with their settings. <b>Attacks per second</b> is now
 * <b>CPS</b>; <b>Target miss chance</b> and <b>Early hit chance</b> are Trigger Bot's <b>Miss chance</b> and <b>Early
 * chance</b>; <b>Mouse over delay</b> and a positive <b>Extra delay</b> become the low end of <b>Reaction</b>, so a
 * chosen wait still waits; <b>Air crits</b> gives way to <b>Wait for crit</b>, on by default as in Trigger Bot. A
 * config that already has Miss cone was saved after that change.
 *
 * <p>Pure, so the mapping can be tested without the game.
 */
public final class SilentAuraSettings {
    /** Speed cap for the old default Aim speed (7). */
    public static final double DEFAULT_CAP = 540;
    static final int OLD_DEFAULT_LEVEL = 7;
    /** The top of Reaction's slider, in ms. */
    static final double REACTION_MAX = 500;

    private SilentAuraSettings() {
    }

    /** Rewrites {@code settings} in place, from any older version to the current settings. */
    public static void migrate(JsonObject settings) {
        migrateAim(settings);
        migrateClicks(settings);
    }

    /** As saved before the aim took Aim Assist's pull. */
    static void migrateAim(JsonObject settings) {
        if (settings.has("speed_cap")) return;
        JsonElement level = settings.get("aim_speed");
        if (level != null && level.isJsonPrimitive() && level.getAsJsonPrimitive().isNumber()) {
            double cap = DEFAULT_CAP * SilentAuraMath.aimSpeed(level.getAsInt())
                    / SilentAuraMath.aimSpeed(OLD_DEFAULT_LEVEL);
            settings.addProperty("speed_cap", Math.round(cap / 5) * 5);
        }
        JsonElement area = settings.get("target_area");
        if (!settings.has("aim_at") && area != null && area.isJsonPrimitive()) {
            // Center was the middle of the hitbox; Closest the point nearest you, which Nearest stands in for
            settings.addProperty("aim_at", "Center".equals(area.getAsString()) ? "Body" : "Nearest");
        }
        settings.remove("aim_speed");
        settings.remove("target_area");
    }

    /** As saved before the clicking took Trigger Bot's and Auto Clicker's code and settings. */
    static void migrateClicks(JsonObject settings) {
        if (settings.has("miss_cone")) return;
        JsonElement aps = settings.get("attacks_per_second");
        if (!settings.has("cps") && aps != null && aps.isJsonArray()) settings.add("cps", aps.deepCopy());
        rename(settings, "target_miss_chance", "miss_chance");
        rename(settings, "early_hit_chance", "early_chance");
        double wait = Math.max(0, number(settings, "mouse_over_delay")) + Math.max(0, number(settings, "extra_delay"));
        if (!settings.has("reaction") && wait > 0) {
            // Trigger Bot's default spread of 50 ms on top of the wait that was chosen, inside the slider's 500 ms
            double low = Math.min(REACTION_MAX, Math.round(wait));
            JsonArray range = new JsonArray();
            range.add(low);
            range.add(Math.min(REACTION_MAX, low + 50));
            settings.add("reaction", range);
        }
        for (String gone : new String[] {"attacks_per_second", "mouse_over_delay", "extra_delay", "air_crits"}) {
            settings.remove(gone);
        }
    }

    private static void rename(JsonObject settings, String from, String to) {
        JsonElement value = settings.remove(from);
        if (value != null && !settings.has(to)) settings.add(to, value);
    }

    private static double number(JsonObject settings, String id) {
        JsonElement e = settings.get(id);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsDouble() : 0;
    }
}
