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
}
