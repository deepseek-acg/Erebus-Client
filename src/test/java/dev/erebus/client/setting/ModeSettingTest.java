package dev.erebus.client.setting;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModeSettingTest {
    private final ModeSetting mode = new ModeSetting("Mode", "", "A", "A", "B", "C");

    @Test
    void cyclesBothWaysAndWrapsAround() {
        mode.cycle(1);
        assertEquals("B", mode.get());
        mode.cycle(-1);
        mode.cycle(-1);
        assertEquals("C", mode.get());
        mode.cycle(1);
        assertEquals("A", mode.get());
    }

    /** A row with one choice would be a control that does nothing when clicked. */
    @Test
    void aSingleModeIsNotShown() {
        assertFalse(ModeSetting.of("Mode", "A", "A").isVisible());
        assertTrue(mode.isVisible());
        assertFalse(mode.visibleWhen(() -> false).isVisible());
    }

    @Test
    void aSavedModeLoadsAndAnUnknownOneIsIgnored() {
        mode.fromJson(new JsonPrimitive("B"));
        assertTrue(mode.is("B"));
        mode.fromJson(new JsonPrimitive("gone"));
        assertTrue(mode.is("B"));
        assertEquals("B", mode.toJson().getAsString());
    }
}
