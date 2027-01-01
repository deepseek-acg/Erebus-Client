package dev.erebus.client.module.player.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

class LayoutTest {
    private static final SavedStack DIRT = new SavedStack("minecraft:dirt", "");

    @Test
    void theHandsAreTheHotbarAndTheOffhand() {
        Layout all = new Layout(Map.of(0, DIRT, 8, DIRT, 9, DIRT, 35, DIRT, 40, DIRT));
        assertEquals(Set.of(0, 8, 40), all.hands().stacks().keySet());
        assertEquals(Set.of(0, 8, 9, 35), all.without(40).stacks().keySet());
    }
}
