package dev.erebus.client.module.combat.silentaura;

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
 * <p>Pure, so the mapping can be tested without the game.
 */
public final class SilentAuraSettings {
    /** Speed cap for the old default Aim speed (7). */
    public static final double DEFAULT_CAP = 540;
    static final int OLD_DEFAULT_LEVEL = 7;

    private SilentAuraSettings() {
    }

    /** Rewrites {@code settings} in place, as saved before the aim took Aim Assist's pull. */
    public static void migrate(JsonObject settings) {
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
}
