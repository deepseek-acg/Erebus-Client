package dev.erebus.client;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The menu style, whose default changed from the window to the dropdown panels in settings version 6 and which was
 * called Dropdown before there were more than two.
 */
class ClientSettingsTest {
    @Test
    void anOlderConfigMovesToTheNewMenuOnce() {
        ClientSettings c = new ClientSettings();
        assertEquals("Vape", c.menuStyle.get());
        c.menuStyle.fromSaved(new JsonPrimitive("Window"), 5); // the old default, saved because everything is
        assertEquals("Vape", c.menuStyle.get());
        c.menuStyle.fromSaved(new JsonPrimitive("Window"), 6); // picked since
        assertEquals("Window", c.menuStyle.get());
    }

    @Test
    void namesSavedBeforeTheRenameStillLoad() {
        ClientSettings c = new ClientSettings();
        c.menuStyle.set("Phone");
        c.menuStyle.fromSaved(new JsonPrimitive("Dropdown"), 9);
        assertEquals("Vape", c.menuStyle.get());
        c.menuColors.set("Theme");
        c.menuColors.fromSaved(new JsonPrimitive("Classic"), 9);
        assertEquals("Own", c.menuColors.get());
    }

    @Test
    void menuColorsBelongToEveryMenuWithALookOfItsOwn() {
        ClientSettings c = new ClientSettings();
        assertEquals("Own", c.menuColors.get());
        assertTrue(c.menuColors.isVisible());
        c.menuStyle.set("Classic");
        assertTrue(c.menuColors.isVisible());
        c.menuStyle.set("Window");
        assertFalse(c.menuColors.isVisible());
    }
}
