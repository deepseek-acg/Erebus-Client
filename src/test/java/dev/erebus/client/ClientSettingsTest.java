package dev.erebus.client;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The menu style, whose default changed from the window to the dropdown panels in settings version 6. */
class ClientSettingsTest {
    @Test
    void anOlderConfigMovesToTheNewMenuOnce() {
        ClientSettings c = new ClientSettings();
        assertEquals("Dropdown", c.menuStyle.get());
        c.menuStyle.fromSaved(new JsonPrimitive("Window"), 5); // the old default, saved because everything is
        assertEquals("Dropdown", c.menuStyle.get());
        c.menuStyle.fromSaved(new JsonPrimitive("Window"), 6); // picked since
        assertEquals("Window", c.menuStyle.get());
    }

    @Test
    void menuColorsBelongToTheDropdownMenu() {
        ClientSettings c = new ClientSettings();
        assertEquals("Classic", c.menuColors.get());
        assertTrue(c.menuColors.isVisible());
        c.menuStyle.set("Window");
        assertFalse(c.menuColors.isVisible());
    }
}
