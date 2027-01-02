package dev.erebus.client.gui.style;

import dev.erebus.client.ClientSettings;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The list of menus, and who is asked to pick one. */
class MenuStyleTest {
    @Test
    void theSettingOffersEveryMenu() {
        List<String> labels = Arrays.stream(MenuStyle.values()).map(s -> s.label).toList();
        assertEquals(labels, new ClientSettings().menuStyle.modes());
        assertEquals(labels.size(), new HashSet<>(labels).size());
        for (MenuStyle s : MenuStyle.values()) assertEquals(s, MenuStyle.byLabel(s.label));
        assertEquals(MenuStyle.VAPE, MenuStyle.byLabel("something else"));
    }

    @Test
    void whoNeverPickedAMenuIsAsked() {
        assertTrue(StylePrompt.wanted(false, "Vape", false));
    }

    @Test
    void whoPickedOneIsNot() {
        assertFalse(StylePrompt.wanted(true, "Vape", false));
    }

    /** The window hasn't been the default for long, so whoever has it went and picked it. */
    @Test
    void anotherMenuThanTheDefaultWasPicked() {
        assertFalse(StylePrompt.wanted(false, "Window", false));
    }

    @Test
    void decideLaterHoldsUntilTheGameCloses() {
        assertFalse(StylePrompt.wanted(false, "Vape", true));
    }
}
