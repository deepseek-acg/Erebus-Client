package dev.erebus.client.module.combat.knockbackdelay;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class KnockbackDelaySettingsTest {
    @Test
    void theOldDefaultMovesToYours() {
        JsonObject saved = new JsonObject();
        saved.addProperty("knockback", "Opponent's");
        KnockbackDelaySettings.migrate(saved);
        assertEquals("Yours", saved.get("knockback").getAsString());
    }

    @Test
    void aChoiceSavedSinceHitEffectsExistedStays() {
        JsonObject saved = new JsonObject();
        saved.addProperty("knockback", "Opponent's");
        saved.addProperty("hit_effects", true);
        KnockbackDelaySettings.migrate(saved);
        assertEquals("Opponent's", saved.get("knockback").getAsString());
    }

    @Test
    void aConfigFromBeforeTheChoiceGetsTheNewDefault() {
        JsonObject saved = new JsonObject();
        saved.addProperty("chance", 100);
        KnockbackDelaySettings.migrate(saved);
        assertFalse(saved.has("knockback"), "nothing to move: the setting loads its default, Yours");
    }

    @Test
    void theOldDelayDefaultMovesTo500() {
        JsonObject saved = new JsonObject();
        saved.addProperty("air_delay", 250);
        saved.addProperty("ground_delay", 900);
        KnockbackDelaySettings.migrate(saved);
        assertEquals(500, saved.get("air_delay").getAsInt(), "the old default");
        assertEquals(900, saved.get("ground_delay").getAsInt(), "a value you chose stays");
    }

    @Test
    void aDelaySavedSinceReleaseOnHitExistedStays() {
        JsonObject saved = new JsonObject();
        saved.addProperty("air_delay", 250);
        saved.addProperty("release_on_hit", true);
        KnockbackDelaySettings.migrate(saved);
        assertEquals(250, saved.get("air_delay").getAsInt());
    }
}
