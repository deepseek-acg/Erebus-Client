package dev.erebus.client.module.combat.knockbackdelay;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Brings a saved KnockbackDelay config from an older version up to date before it is read. */
public final class KnockbackDelaySettings {
    private KnockbackDelaySettings() {
    }

    /** The Air Delay and Ground Delay default before 0.9.54, in milliseconds. */
    static final int OLD_DEFAULT_DELAY_MS = 250;
    /** The Air Delay and Ground Delay default from 0.9.54 to 0.9.58, in milliseconds. */
    static final int RELEASE_ON_HIT_DELAY_MS = 500;
    /** The Air Delay and Ground Delay default since 0.9.59, in milliseconds. */
    public static final int DEFAULT_DELAY_MS = 3000;

    /**
     * Two older defaults are brought up to date, each only in a config saved before the setting that marks its
     * version existed, so a choice saved since stays:
     * <ul>
     * <li>Opponent's was the default Knockback only in 0.9.52, the version that added the choice; Yours is now. A
     * config saved before Hit effects (0.9.53) holds Opponent's only because it was the default, so it moves to
     * Yours.</li>
     * <li>Air Delay and Ground Delay were 250 ms by default before Release on hit (0.9.54). A hold now ends at your
     * hit, so the delay is only its longest length, and 250 ms leaves too little time to hit back; a saved 250 moves
     * to the then new 500.</li>
     * <li>Before Release below health (0.9.59) another hit on you ended every hold, so holds were short and the
     * opponent barely froze; Yours was the default and the delays were 500 ms. A hold now lasts its full delay unless
     * your health or the queued knockbacks reach their limits, and Opponent's with 3000 ms is the default that freezes
     * the opponent while your hits land. A config saved before that holds Yours and 500 ms only as defaults, so they
     * move to Opponent's and 3000 ms; Release when hittable, which that version removed, is dropped.</li>
     * </ul>
     */
    public static void migrate(JsonObject saved) {
        if (saved == null) return;
        if (!saved.has("hit_effects") && saved.has("knockback")) {
            JsonElement mode = saved.get("knockback");
            if (mode.isJsonPrimitive() && "Opponent's".equals(mode.getAsString())) {
                saved.addProperty("knockback", "Yours");
            }
        }
        if (!saved.has("release_on_hit")) {
            raiseOldDefault(saved, "air_delay", OLD_DEFAULT_DELAY_MS, RELEASE_ON_HIT_DELAY_MS);
            raiseOldDefault(saved, "ground_delay", OLD_DEFAULT_DELAY_MS, RELEASE_ON_HIT_DELAY_MS);
        }
        if (!saved.has("release_below_health")) {
            JsonElement mode = saved.get("knockback");
            if (mode != null && mode.isJsonPrimitive() && "Yours".equals(mode.getAsString())) {
                saved.addProperty("knockback", "Opponent's");
            }
            raiseOldDefault(saved, "air_delay", RELEASE_ON_HIT_DELAY_MS, DEFAULT_DELAY_MS);
            raiseOldDefault(saved, "ground_delay", RELEASE_ON_HIT_DELAY_MS, DEFAULT_DELAY_MS);
            saved.remove("release_when_hittable");
        }
    }

    private static void raiseOldDefault(JsonObject saved, String key, int oldDefault, int newDefault) {
        JsonElement e = saved.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return;
        if (e.getAsDouble() == oldDefault) saved.addProperty(key, newDefault);
    }
}
