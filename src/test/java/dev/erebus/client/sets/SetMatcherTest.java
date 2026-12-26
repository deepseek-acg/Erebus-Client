package dev.erebus.client.sets;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static dev.erebus.client.sets.Material.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SetMatcherTest {
    private static List<ModuleSet> defaults() {
        List<ModuleSet> l = new ArrayList<>();
        for (SetPresets.Preset p : SetPresets.ALL) l.add(p.create());
        return l;
    }

    private static String pick(Set<Material> kit) {
        ModuleSet s = SetMatcher.best(defaults(), kit, null);
        return s == null ? null : s.name;
    }

    @Test
    void eachGamemodesKitPicksItsOwnSet() {
        assertEquals("Crystal", pick(EnumSet.of(CRYSTAL, OBSIDIAN, ANCHOR, GLOWSTONE, TOTEM, PEARL, XP, GAPPLE, NETHERITE, SWORD)));
        assertEquals("Sword", pick(EnumSet.of(SWORD)));
        assertEquals("Axe", pick(EnumSet.of(AXE, SHIELD, SWORD, BOW)));
        assertEquals("UHC", pick(EnumSet.of(SWORD, AXE, SHIELD, BOW, LAVA, COBWEB, GAPPLE)));
        assertEquals("Pot", pick(EnumSet.of(SWORD, HEAL_SPLASH, BUFF_SPLASH, PEARL)));
        assertEquals("Neth Pot", pick(EnumSet.of(SWORD, HEAL_SPLASH, BUFF_SPLASH, TOTEM, XP, GAPPLE, NETHERITE, PEARL)));
        assertEquals("SMP", pick(EnumSet.of(SWORD, AXE, SHIELD, TOTEM, PEARL, GAPPLE, XP, NETHERITE, BUFF_SPLASH)));
        assertEquals("Mace", pick(EnumSet.of(MACE, WIND_CHARGE, AXE, SHIELD, SWORD, TOTEM, PEARL, ELYTRA)));
    }

    @Test
    void aKitMissingAFewItemsStillPicksItsGamemode() {
        // crystals without anchors, no experience
        assertEquals("Crystal", pick(EnumSet.of(CRYSTAL, OBSIDIAN, SWORD)));
        assertEquals("Crystal", pick(EnumSet.of(CRYSTAL, OBSIDIAN, TOTEM, PEARL, SWORD)));
        // a mace and wind charges, nothing else of Mace's kit
        assertEquals("Mace", pick(EnumSet.of(MACE, WIND_CHARGE, SWORD)));
        // Pot with no buff potions
        assertEquals("Pot", pick(EnumSet.of(SWORD, HEAL_SPLASH)));
    }

    @Test
    void shieldNukerBelongsToMace() {
        assertTrue(SetPresets.byId("mace").modules().contains("Shield Nuker"));
        assertEquals(EnumSet.of(MACE), SetPresets.needs(List.of("Shield Nuker")));
    }

    @Test
    void noKitPicksNothing() {
        assertNull(pick(EnumSet.noneOf(Material.class)));
        assertNull(pick(EnumSet.of(GLOWSTONE)));
    }

    @Test
    void theActiveSetIsKeptOnANearTie() {
        List<ModuleSet> sets = defaults();
        ModuleSet axe = sets.stream().filter(s -> s.name.equals("Axe")).findFirst().orElseThrow();
        // a sword and an axe: Axe and Sword are close; whichever is active stays
        Set<Material> kit = EnumSet.of(SWORD, AXE);
        assertEquals("Axe", SetMatcher.best(sets, kit, axe).name);
    }

    @Test
    void aSetWithNoItemsIsNeverPicked() {
        ModuleSet empty = new ModuleSet("Building");
        empty.modules.add("Freecam");
        assertNull(SetMatcher.best(List.of(empty), EnumSet.of(SWORD, CRYSTAL), null));
    }

    @Test
    void newSetsStartWithTheItemsTheirModulesUse() {
        assertEquals(EnumSet.of(CRYSTAL, OBSIDIAN, TOTEM), SetPresets.needs(List.of("Crystal Aura", "Auto Totem", "Freecam")));
    }
}
