package dev.erebus.client.setting;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModeSettingTest {
    private boolean open;
    private final ModeSetting mode = new ModeSetting("Mode", "", "A", "A", "B").lock("B", () -> open);

    @Test
    void aLockedModeIsNotOffered() {
        assertEquals(List.of("A"), mode.modes());
        mode.cycle(1);
        assertEquals("A", mode.get());
        open = true;
        assertEquals(List.of("A", "B"), mode.modes());
        mode.cycle(1);
        assertEquals("B", mode.get());
    }

    /** A row with one choice would be a control that does nothing when clicked. */
    @Test
    void aSingleModeOnOfferIsNotShown() {
        assertFalse(mode.isVisible());
        open = true;
        assertTrue(mode.isVisible());
        assertFalse(mode.visibleWhen(() -> false).isVisible());
    }

    /** A saved choice reads as the default while locked, survives being saved again, and is back once it opens. */
    @Test
    void aSavedLockedModeIsKept() {
        mode.fromJson(new JsonPrimitive("B"));
        assertTrue(mode.is("A"));
        assertFalse(mode.is("B"));
        mode.cycle(1);
        assertEquals("B", mode.toJson().getAsString());
        open = true;
        assertTrue(mode.is("B"));
    }
}
