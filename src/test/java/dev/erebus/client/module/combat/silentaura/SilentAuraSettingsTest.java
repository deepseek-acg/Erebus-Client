package dev.erebus.client.module.combat.silentaura;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SilentAuraSettingsTest {
    private static JsonObject old(int level, String area) {
        JsonObject o = new JsonObject();
        o.addProperty("aim_speed", level);
        o.addProperty("target_area", area);
        return o;
    }

    /** The old default Aim speed becomes the new default cap; others keep their place relative to it. */
    @Test
    void aimSpeedBecomesASpeedCapRelativeToTheOldDefault() {
        JsonObject d = old(7, "Center");
        SilentAuraSettings.migrate(d);
        assertEquals(SilentAuraSettings.DEFAULT_CAP, d.get("speed_cap").getAsDouble(), 1e-9);
        JsonObject slow = old(1, "Center");
        SilentAuraSettings.migrate(slow);
        assertEquals(140, slow.get("speed_cap").getAsDouble(), 1e-9); // 540 * 230 / 890, to 5
        JsonObject fast = old(10, "Center");
        SilentAuraSettings.migrate(fast);
        assertEquals(740, fast.get("speed_cap").getAsDouble(), 1e-9); // 540 * 1220 / 890, to 5
        assertFalse(fast.has("aim_speed"));
    }

    @Test
    void targetAreaBecomesAimAt() {
        JsonObject center = old(7, "Center");
        SilentAuraSettings.migrate(center);
        assertEquals("Body", center.get("aim_at").getAsString());
        JsonObject closest = old(7, "Closest");
        SilentAuraSettings.migrate(closest);
        assertEquals("Nearest", closest.get("aim_at").getAsString());
        assertFalse(closest.has("target_area"));
    }

    /** A config saved after the change keeps every value in it. */
    @Test
    void aNewConfigIsLeftAlone() {
        JsonObject o = new JsonObject();
        o.addProperty("speed_cap", 300);
        o.addProperty("aim_at", "Head");
        SilentAuraSettings.migrate(o);
        assertEquals(300, o.get("speed_cap").getAsInt());
        assertEquals("Head", o.get("aim_at").getAsString());
    }
}
