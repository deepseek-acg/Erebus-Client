package dev.erebus.client.input;

import dev.erebus.client.setting.KeybindSetting;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeyUsesTest {
    private final Object drop = new Object(), aura = new Object(), map = new Object();
    private final List<KeyUses.Use> all = List.of(new KeyUses.Use(20, drop, "Drop"), new KeyUses.Use(20, aura, "Aura"),
            new KeyUses.Use(16, map, "Map"), new KeyUses.Use(KeybindSetting.NONE, new Object(), "Unbound"));

    @Test
    void aKeyIsNotInItsOwnWay() {
        assertEquals(List.of("Drop"), KeyUses.others(all, 20, aura));
        assertEquals(List.of(), KeyUses.others(all, 16, map));
        assertEquals(List.of("Map"), KeyUses.others(all, 16, null));
    }

    @Test
    void unboundKeysDoNotMeet() {
        assertEquals(List.of(), KeyUses.others(all, KeybindSetting.NONE, aura));
    }
}
