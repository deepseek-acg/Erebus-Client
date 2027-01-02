package dev.erebus.client.module.player.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.erebus.client.module.player.layout.SavedStack.Match;
import org.junit.jupiter.api.Test;

class SavedStackTest {
    private static Match match(String a, String b) {
        return new SavedStack(a, "").match(new SavedStack(b, ""));
    }

    @Test
    void theSameItemWithTheSameEnchantmentsIsExact() {
        SavedStack mace = new SavedStack("minecraft:mace", "minecraft:density 5");
        assertEquals(Match.EXACT, mace.match(new SavedStack("minecraft:mace", "minecraft:density 5")));
        assertEquals(Match.SAME_ITEM, mace.match(new SavedStack("minecraft:mace", "minecraft:wind_burst 3")));
    }

    @Test
    void anotherMaterialOrColorDoesTheSameJob() {
        assertEquals(Match.SAME_KIND, match("minecraft:netherite_sword", "minecraft:diamond_sword"));
        assertEquals(Match.SAME_KIND, match("minecraft:red_wool", "minecraft:light_blue_wool"));
        assertEquals(Match.SAME_KIND, match("minecraft:golden_apple", "minecraft:enchanted_golden_apple"));
    }

    @Test
    void aPickaxeIsNoAxe() {
        assertNull(match("minecraft:netherite_axe", "minecraft:netherite_pickaxe"));
        assertNull(match("minecraft:netherite_sword", "minecraft:netherite_axe"));
    }

    @Test
    void itemsWithoutAKindOnlyMatchThemselves() {
        assertNull(match("minecraft:obsidian", "minecraft:crying_obsidian"));
        assertNull(match("minecraft:splash_potion|minecraft:strength", "minecraft:splash_potion|minecraft:healing"));
    }
}
