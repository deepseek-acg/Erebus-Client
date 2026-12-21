package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Parsing chat item names and mapping them to categories, resources and icons. */
class ItemCatalogTest {
    @Test
    void parsesCountsAndResourceNames() {
        assertEquals(new ItemCatalog.Parsed("Emerald", 2), ItemCatalog.parse("2 Emeralds"));
        assertEquals(new ItemCatalog.Parsed("Emerald", 1), ItemCatalog.parse("Emeralds!"));
        assertEquals(new ItemCatalog.Parsed("Iron", 4), ItemCatalog.parse("4x Iron"));
        assertEquals(new ItemCatalog.Parsed("Iron", 1), ItemCatalog.parse("Iron Ingot"));
        assertEquals(new ItemCatalog.Parsed("Wool", 12), ItemCatalog.parse("12 Wool"));
        assertEquals(new ItemCatalog.Parsed("Fire Charge", 1), ItemCatalog.parse("Fire Charge"));
        assertEquals(new ItemCatalog.Parsed("Diamond", 1), ItemCatalog.parse("diamond"));
        assertEquals(new ItemCatalog.Parsed("Gold", 3), ItemCatalog.parse("3 Gold Ingots."));
    }

    @Test
    void canonicalNamesAreStableForResources() {
        assertEquals("Iron", ItemCatalog.canonical("iron ingot"));
        assertEquals("Gold", ItemCatalog.canonical("Gold Ingots"));
        assertEquals("Diamond", ItemCatalog.canonical("diamonds"));
        assertEquals("Emerald", ItemCatalog.canonical("EMERALDS"));
        assertEquals("Sharpened Swords", ItemCatalog.canonical("Sharpened Swords"));
        assertEquals("Fire Charge", ItemCatalog.canonical(" Fire  Charge "));
    }

    @Test
    void resourcesAreRecognisedAndNotOtherGoldItems() {
        assertTrue(ItemCatalog.isResource("Emerald"));
        assertTrue(ItemCatalog.isResource("2 Diamonds"));
        assertTrue(ItemCatalog.isResource("Iron Ingot"));
        assertTrue(ItemCatalog.isResource("Gold Ingot"));
        assertFalse(ItemCatalog.isResource("Golden Apple"));
        assertFalse(ItemCatalog.isResource("Golden Pickaxe"));
        assertFalse(ItemCatalog.isResource("Diamond Sword"));
        assertFalse(ItemCatalog.isResource(null));
    }

    @Test
    void categoriesGroupCommonBedWarsItems() {
        assertEquals(ItemCatalog.RESOURCES, ItemCatalog.category("2 Emeralds"));
        assertEquals(ItemCatalog.RESOURCES, ItemCatalog.category("Iron"));
        assertEquals(ItemCatalog.GEAR, ItemCatalog.category("Diamond Sword"));
        assertEquals(ItemCatalog.GEAR, ItemCatalog.category("Iron Chestplate"));
        assertEquals(ItemCatalog.TOOLS, ItemCatalog.category("Iron Pickaxe"));
        assertEquals(ItemCatalog.TOOLS, ItemCatalog.category("Shears"));
        assertEquals(ItemCatalog.COMBAT, ItemCatalog.category("Fire Charge"));
        assertEquals(ItemCatalog.COMBAT, ItemCatalog.category("Golden Apple"));
        assertEquals(ItemCatalog.COMBAT, ItemCatalog.category("TNT"));
        assertEquals(ItemCatalog.BLOCKS, ItemCatalog.category("Wool"));
        assertEquals(ItemCatalog.BLOCKS, ItemCatalog.category("Obsidian"));
        assertEquals(ItemCatalog.BLOCKS, ItemCatalog.category("End Stone"));
        assertEquals(ItemCatalog.OTHER, ItemCatalog.category("Sharpened Swords"));
    }

    @Test
    void iconIdsUseCommonAliases() {
        assertEquals("minecraft:emerald", ItemCatalog.iconId("2 Emeralds"));
        assertEquals("minecraft:iron_ingot", ItemCatalog.iconId("Iron"));
        assertEquals("minecraft:gold_ingot", ItemCatalog.iconId("Gold"));
        assertEquals("minecraft:white_wool", ItemCatalog.iconId("Wool"));
        assertEquals("minecraft:fire_charge", ItemCatalog.iconId("Fire Charge"));
        assertEquals("minecraft:fishing_rod", ItemCatalog.iconId("Fishing Rod"));
        assertEquals("minecraft:diamond_chestplate", ItemCatalog.iconId("Diamond Armor"));
        assertEquals("minecraft:leather_boots", ItemCatalog.iconId("leather boots"));
        assertEquals("", ItemCatalog.iconId(""));
        assertEquals("", ItemCatalog.iconId(null));
    }
}
