package dev.erebus.client.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuStateTest {
    @BeforeEach
    void empty() {
        MenuState.load(new JsonObject());
    }

    @Test
    void whatIsSavedComesBack() {
        MenuState.toggleFavorite("Crystal Aura");
        MenuState.toggleFavorite("Auto Totem");
        MenuState.toggleFavorite("Auto Totem");
        MenuState.toggleFolded("combat:Defense");
        MenuState.spot("combat", 40, 60);
        JsonObject saved = MenuState.save();

        MenuState.load(new JsonObject());
        assertFalse(MenuState.favorite("Crystal Aura"));
        assertFalse(MenuState.moved());

        MenuState.load(saved);
        assertTrue(MenuState.favorite("Crystal Aura"));
        assertFalse(MenuState.favorite("Auto Totem"));
        assertTrue(MenuState.folded("combat:Defense"));
        assertEquals(new MenuState.Spot(40, 60), MenuState.spot("combat"));
        MenuState.tidy();
        assertNull(MenuState.spot("combat"));
    }

    @Test
    void aBrokenFileIsReadAsFarAsItGoes() {
        MenuState.load(JsonParser.parseString("{\"favorites\":[\"Blink\",{}],\"folded\":3,"
                + "\"panels\":{\"a\":{\"x\":\"no\",\"y\":1},\"b\":[],\"c\":{\"x\":5,\"y\":6}}}").getAsJsonObject());
        assertTrue(MenuState.favorite("Blink"));
        assertNull(MenuState.spot("a"));
        assertEquals(new MenuState.Spot(5, 6), MenuState.spot("c"));
    }
}
