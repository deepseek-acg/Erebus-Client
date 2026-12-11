package dev.erebus.client.module.movement;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** A config saved before 0.9.37 takes the new defaults, and a choice made after it is kept. */
class ClutchSettingsTest {
    private static JsonObject config(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    /** Edge guard 0 meant off: the new Bridge guard is off, not the new Always default. */
    @Test
    void anEdgeGuardThatWasOffStaysOff() {
        JsonObject o = config("{\"edge_guard\": 0, \"max_blocks\": 4}");
        ClutchSettings.migrate(o);
        assertEquals("Off", o.get("bridge_guard").getAsString());
        assertEquals(3, o.get("guard_for").getAsInt());
        assertEquals(5, o.get("max_blocks").getAsInt(), "the old default was not a choice");
    }

    /** A timed edge guard becomes the same time after catches. */
    @Test
    void aTimedEdgeGuardBecomesAfterCatches() {
        JsonObject o = config("{\"edge_guard\": 6, \"max_blocks\": 6}");
        ClutchSettings.migrate(o);
        assertEquals("After catches", o.get("bridge_guard").getAsString());
        assertEquals(6, o.get("guard_for").getAsInt());
        assertEquals(6, o.get("max_blocks").getAsInt(), "a saved 6 was picked, not the old default");
    }

    /** A config that already has Bridge guard was saved after the change: every value in it is the player's. */
    @Test
    void aNewConfigIsLeftAlone() {
        JsonObject o = config("{\"bridge_guard\": \"Always\", \"guard_for\": 3, \"max_blocks\": 4}");
        ClutchSettings.migrate(o);
        assertEquals("Always", o.get("bridge_guard").getAsString());
        assertEquals(4, o.get("max_blocks").getAsInt(), "4 chosen under the new default is kept");
    }

    /** No settings to migrate (a module with a saved on/off only): nothing happens. */
    @Test
    void anEmptyConfigIsLeftAlone() {
        JsonObject o = config("{}");
        ClutchSettings.migrate(o);
        assertFalse(o.has("bridge_guard"));
        assertFalse(o.has("max_blocks"));
    }
}
