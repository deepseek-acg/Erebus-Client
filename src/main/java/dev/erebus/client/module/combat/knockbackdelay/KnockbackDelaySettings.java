package dev.erebus.client.module.combat.knockbackdelay;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Brings a saved KnockbackDelay config from an older version up to date before it is read. */
public final class KnockbackDelaySettings {
    private KnockbackDelaySettings() {
    }

    /**
     * Opponent's was the default Knockback only in 0.9.52, the version that added the choice; Yours is now. A config
     * saved before Hit effects existed holds Opponent's only because it was the default, so it moves to Yours; a
     * choice saved since then stays.
     */
    public static void migrate(JsonObject saved) {
        if (saved == null || saved.has("hit_effects") || !saved.has("knockback")) return;
        JsonElement mode = saved.get("knockback");
        if (mode.isJsonPrimitive() && "Opponent's".equals(mode.getAsString())) saved.addProperty("knockback", "Yours");
    }
}
