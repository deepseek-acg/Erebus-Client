package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.GearReader.Gear;
import dev.erebus.client.module.misc.bedwars.GearReader.Seen;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GearReaderTest {
    private static Seen seen(String main, String off) {
        return new Seen("", "", "", "", main, off, Map.of(), Map.of(), false);
    }

    @Test
    void armourFromLegsAndBoots() {
        Gear g = GearReader.read(new Seen("", "", "minecraft:iron_leggings", "minecraft:leather_boots", "", "",
                Map.of(), Map.of(), false), null);
        assertEquals(2, g.armour());
        Gear chain = GearReader.read(new Seen("", "", "minecraft:chainmail_leggings", "minecraft:chainmail_boots", "",
                "", Map.of(), Map.of(), false), null);
        assertEquals(1, chain.armour());
        Gear dia = GearReader.read(new Seen("", "", "minecraft:diamond_leggings", "minecraft:diamond_boots", "", "",
                Map.of(), Map.of(), false), null);
        assertEquals(3, dia.armour());
        Gear none = GearReader.read(new Seen("", "", "", "", "", "", Map.of(), Map.of(), false), null);
        assertEquals(0, none.armour());
        // a higher tier seen before stays, even in an empty slot now
        assertEquals(1, GearReader.read(seen("", ""), chain).armour());
        assertEquals(2, GearReader.read(seen("", ""), g).armour());
    }

    @Test
    void swordTiers() {
        assertEquals(0, GearReader.read(seen("minecraft:wooden_sword", ""), null).sword());
        assertEquals(1, GearReader.read(seen("minecraft:stone_sword", ""), null).sword());
        assertEquals(2, GearReader.read(seen("minecraft:iron_sword", ""), null).sword());
        Gear dia = GearReader.read(seen("minecraft:diamond_sword", ""), null);
        assertEquals(3, dia.sword());
        // holding a fire charge now keeps the diamond sword seen before
        assertEquals(3, GearReader.read(seen("minecraft:fire_charge", ""), dia).sword());
        assertEquals(0, GearReader.read(seen("minecraft:iron_pickaxe", ""), null).sword());
    }

    @Test
    void toolsAndSpecialsAccumulate() {
        Gear g = GearReader.read(seen("minecraft:iron_pickaxe", ""), null);
        assertTrue(g.tools().contains("iron pickaxe"));
        g = GearReader.read(seen("minecraft:diamond_axe", "minecraft:fire_charge"), g);
        assertTrue(g.tools().contains("iron pickaxe"), "the pickaxe seen before is kept");
        assertTrue(g.tools().contains("diamond axe"));
        assertTrue(g.specials().contains("fire charge"));
        g = GearReader.read(seen("minecraft:shears", "minecraft:tnt"), g);
        assertTrue(g.tools().contains("shears"));
        assertTrue(g.specials().contains("tnt"));
        assertTrue(g.specials().contains("fire charge"));
        for (String[] pair : new String[][]{{"ender_pearl", "ender pearl"}, {"egg", "egg"},
                {"golden_apple", "golden apple"}, {"bow", "bow"}, {"crossbow", "crossbow"},
                {"water_bucket", "water bucket"}, {"sponge", "sponge"},
                {"iron_golem_spawn_egg", "iron golem spawn egg"}}) {
            Gear one = GearReader.read(seen("minecraft:" + pair[0], ""), null);
            assertTrue(one.specials().contains(pair[1]), pair[0]);
        }
    }

    @Test
    void sharpnessAndProtectionInferred() {
        Gear g = GearReader.read(new Seen("", "", "", "minecraft:iron_boots", "minecraft:iron_sword", "",
                Map.of("minecraft:sharpness", 1), Map.of("minecraft:protection", 2), false), null);
        assertEquals(1, g.sharpness());
        assertEquals(2, g.protection());
        Gear again = GearReader.read(seen("", ""), g);
        assertEquals(1, again.sharpness());
        assertEquals(2, again.protection());
    }

    @Test
    void invisibleFlag() {
        Gear g = GearReader.read(new Seen("", "", "", "", "", "", Map.of(), Map.of(), true), null);
        assertTrue(g.invisible());
        Gear vis = GearReader.read(new Seen("", "", "", "", "", "", Map.of(), Map.of(), false), g);
        assertFalse(vis.invisible());
    }

    @Test
    void emptyAndMissingSlotsAreSafe() {
        Gear g = GearReader.read(new Seen(null, null, null, null, "", "", null, null, false), null);
        assertEquals(0, g.armour());
        assertEquals(0, g.sword());
        assertEquals(Set.of(), g.tools());
        assertEquals(Set.of(), g.specials());
    }
}
