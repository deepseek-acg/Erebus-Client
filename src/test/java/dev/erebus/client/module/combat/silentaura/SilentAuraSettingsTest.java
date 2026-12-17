package dev.erebus.client.module.combat.silentaura;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    /** The old click settings as a config saved before the clicking became Trigger Bot's and Auto Clicker's. */
    private static JsonObject oldClicks(double mouseOver, double extra) {
        JsonObject o = new JsonObject();
        JsonArray aps = new JsonArray();
        aps.add(9.0);
        aps.add(14.0);
        o.add("attacks_per_second", aps);
        o.addProperty("target_miss_chance", 10.0);
        o.addProperty("early_hit_chance", 5.0);
        o.addProperty("mouse_over_delay", mouseOver);
        o.addProperty("extra_delay", extra);
        o.addProperty("air_crits", true);
        o.addProperty("select_first_hit", true);
        return o;
    }

    @Test
    void oldClickSettingsBecomeTheClickerModulesOnes() {
        JsonObject o = oldClicks(0, 0);
        SilentAuraSettings.migrate(o);
        assertEquals(9.0, o.getAsJsonArray("cps").get(0).getAsDouble(), 1e-9);
        assertEquals(14.0, o.getAsJsonArray("cps").get(1).getAsDouble(), 1e-9);
        assertEquals(10.0, o.get("miss_chance").getAsDouble(), 1e-9);
        assertEquals(5.0, o.get("early_chance").getAsDouble(), 1e-9);
        assertTrue(o.get("select_first_hit").getAsBoolean()); // Silent Aura's own hold stays as it was
        assertFalse(o.has("reaction")); // no wait was chosen: Trigger Bot's default Reaction
        for (String gone : new String[] {"attacks_per_second", "target_miss_chance", "early_hit_chance",
                "mouse_over_delay", "extra_delay", "air_crits"}) {
            assertFalse(o.has(gone), gone);
        }
    }

    /** A chosen wait still waits: Mouse over delay plus a positive Extra delay is the low end of Reaction. */
    @Test
    void aChosenWaitBecomesTheReaction() {
        JsonObject o = oldClicks(120, 80);
        SilentAuraSettings.migrate(o);
        assertEquals(200, o.getAsJsonArray("reaction").get(0).getAsDouble(), 1e-9);
        assertEquals(250, o.getAsJsonArray("reaction").get(1).getAsDouble(), 1e-9);
        JsonObject early = oldClicks(0, -150); // a negative Extra delay clicked early: no wait to carry over
        SilentAuraSettings.migrate(early);
        assertFalse(early.has("reaction"));
        JsonObject long_ = oldClicks(1000, 0); // past the slider's end: clamped to it
        SilentAuraSettings.migrate(long_);
        assertEquals(500, long_.getAsJsonArray("reaction").get(0).getAsDouble(), 1e-9);
        assertEquals(500, long_.getAsJsonArray("reaction").get(1).getAsDouble(), 1e-9);
    }

    /** A config saved after the clicking changed keeps its click settings. */
    @Test
    void aNewClickConfigIsLeftAlone() {
        JsonObject o = new JsonObject();
        o.addProperty("miss_cone", 8.0);
        o.addProperty("miss_chance", 3.0);
        o.addProperty("target_miss_chance", 40.0); // stale key from a hand edit: not read
        SilentAuraSettings.migrate(o);
        assertEquals(3.0, o.get("miss_chance").getAsDouble(), 1e-9);
    }
}
