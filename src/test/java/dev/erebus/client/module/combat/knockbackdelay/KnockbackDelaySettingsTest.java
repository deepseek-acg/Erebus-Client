package dev.erebus.client.module.combat.knockbackdelay;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class KnockbackDelaySettingsTest {
    @Test
    void theOldDefaultMovesToYoursWhileYoursWasTheDefault() {
        JsonObject saved = new JsonObject();
        saved.addProperty("knockback", "Opponent's");
        saved.addProperty("release_below_health", 8);
        KnockbackDelaySettings.migrate(saved);
        assertEquals("Yours", saved.get("knockback").getAsString());
    }

    @Test
    void aChoiceSavedSinceHitEffectsExistedStays() {
        JsonObject saved = new JsonObject();
        saved.addProperty("knockback", "Opponent's");
        saved.addProperty("hit_effects", true);
        saved.addProperty("release_below_health", 8);
        KnockbackDelaySettings.migrate(saved);
        assertEquals("Opponent's", saved.get("knockback").getAsString());
    }

    @Test
    void aConfigFromBeforeTheChoiceGetsTheNewDefault() {
        JsonObject saved = new JsonObject();
        saved.addProperty("chance", 100);
        KnockbackDelaySettings.migrate(saved);
        assertFalse(saved.has("knockback"), "nothing to move: the setting loads its default, Opponent's");
    }

    @Test
    void theOldDelayDefaultMovesTo500WhileThatWasTheDefault() {
        JsonObject saved = new JsonObject();
        saved.addProperty("air_delay", 250);
        saved.addProperty("ground_delay", 900);
        saved.addProperty("release_below_health", 8);
        KnockbackDelaySettings.migrate(saved);
        assertEquals(500, saved.get("air_delay").getAsInt(), "the old default");
        assertEquals(900, saved.get("ground_delay").getAsInt(), "a value you chose stays");
    }

    @Test
    void aDelaySavedSinceReleaseOnHitExistedStays() {
        JsonObject saved = new JsonObject();
        saved.addProperty("air_delay", 250);
        saved.addProperty("release_on_hit", true);
        saved.addProperty("release_below_health", 8);
        KnockbackDelaySettings.migrate(saved);
        assertEquals(250, saved.get("air_delay").getAsInt());
    }

    @Test
    void aConfigFromBeforeTheHealthFloorMovesToOpponentsAndLongHolds() {
        JsonObject saved = new JsonObject();
        saved.addProperty("knockback", "Yours");
        saved.addProperty("hit_effects", true);
        saved.addProperty("release_on_hit", true);
        saved.addProperty("release_when_hittable", true);
        saved.addProperty("air_delay", 500);
        saved.addProperty("ground_delay", 1200);
        KnockbackDelaySettings.migrate(saved);
        assertEquals("Opponent's", saved.get("knockback").getAsString());
        assertEquals(3000, saved.get("air_delay").getAsInt(), "the 0.9.54 default");
        assertEquals(1200, saved.get("ground_delay").getAsInt(), "a value you chose stays");
        assertFalse(saved.has("release_when_hittable"), "the removed setting is dropped");
    }

    @Test
    void theOldestConfigEndsAtTheNewDefaults() {
        JsonObject saved = new JsonObject();
        saved.addProperty("knockback", "Opponent's");
        saved.addProperty("air_delay", 250);
        KnockbackDelaySettings.migrate(saved);
        assertEquals("Opponent's", saved.get("knockback").getAsString());
        assertEquals(3000, saved.get("air_delay").getAsInt(), "250, then 500, then 3000");
    }

    @Test
    void choicesSavedSinceTheHealthFloorExistedStay() {
        JsonObject saved = new JsonObject();
        saved.addProperty("knockback", "Yours");
        saved.addProperty("hit_effects", true);
        saved.addProperty("release_on_hit", true);
        saved.addProperty("release_below_health", 0);
        saved.addProperty("air_delay", 500);
        KnockbackDelaySettings.migrate(saved);
        assertEquals("Yours", saved.get("knockback").getAsString());
        assertEquals(500, saved.get("air_delay").getAsInt());
    }
}
