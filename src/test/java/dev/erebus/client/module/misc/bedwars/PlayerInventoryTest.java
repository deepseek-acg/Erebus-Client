package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Event;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.TeamLine;
import dev.erebus.client.module.misc.bedwars.GearReader.Gear;
import dev.erebus.client.module.misc.bedwars.GearReader.Seen;
import dev.erebus.client.module.misc.bedwars.PlayerInventory.Line;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** The best-guess inventory: received items compared with what the player used, holds or lost. */
class PlayerInventoryTest {
    private static final long T0 = 1_000_000;

    private static TeamLine line(String text) {
        TeamLine l = BedwarsTexts.teamLine(text);
        assertNotNull(l, text);
        return l;
    }

    private static Seen armorAnd(String main, String off) {
        return new Seen("minecraft:iron_helmet", "minecraft:iron_chestplate", "minecraft:iron_leggings",
                "minecraft:iron_boots", main, off, Map.of("minecraft:sharpness", 1),
                Map.of("minecraft:protection", 1), false);
    }

    private static Line find(PlayerInventory.Report report, String group, String label) {
        return report.lines().stream().filter(l -> l.group().equals(group) && l.label().equals(label))
                .findFirst().orElse(null);
    }

    @Test
    void bestGuessUsesPackSizesAndDoesNotTreatHeldStacksAsUsed() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        Seen worn = armorAnd("minecraft:iron_sword", "minecraft:golden_apple");
        Gear gear = GearReader.read(worn, null);
        m.seePlayer("Sam", "Blue", worn, gear, new Vec3(0, 70, 0), 20f, T0 + 1000);
        m.apply(new Event.Pickup("Sam", "2 Emeralds"), T0 + 2000);
        m.apply(new Event.Pickup("Sam", "2 Emeralds"), T0 + 3000);
        m.apply(new Event.Upgrade("Sam", "Iron Armor"), T0 + 3500);
        m.apply(new Event.Upgrade("Sam", "Wool"), T0 + 4000);
        m.apply(new Event.Upgrade("Sam", "Golden Apple"), T0 + 4300);
        m.apply(new Event.Upgrade("Sam", "Golden Apple"), T0 + 4400);
        m.apply(new Event.Upgrade("Sam", "Diamond Sword"), T0 + 5000);
        m.apply(new Event.Upgrade("Sam", "Fire Charge"), T0 + 5100);
        m.apply(new Event.Upgrade("Sam", "Fire Charge"), T0 + 5200);
        m.apply(new Event.Upgrade("Sam", "Fire Charge"), T0 + 5300);
        m.apply(new Event.Upgrade("Sam", "Shears"), T0 + 5400);
        PlayerInventory.Report report = PlayerInventory.of(m.player("Sam"), T0 + 6000);
        List<Line> lines = report.lines();
        assertNotNull(find(report, "Equipped", "Iron Helmet"), lines.toString());
        assertEquals(4, report.counts().getOrDefault("Equipped", 0));
        assertEquals(2, report.counts().getOrDefault("Held", 0));
        assertNotNull(find(report, "Held", "Golden Apple"), lines.toString());
        assertTrue(lines.stream().noneMatch(l -> l.group().equals("Bought") || l.group().equals("Picked up")
                || l.group().equals("Seen")), "history groups are replaced by the current guess: " + lines);

        Line wool = find(report, "Blocks", "Wool");
        assertNotNull(wool, lines.toString());
        assertTrue(wool.detail().contains("×16"), wool.detail());
        assertTrue(wool.detail().contains("bought 16"), wool.detail());

        Line apple = find(report, "Combat", "Golden Apple");
        assertNotNull(apple, lines.toString());
        assertTrue(apple.detail().startsWith("×2"), "holding a stack does not consume it: " + apple.detail());
        assertTrue(apple.detail().contains("bought 2"), apple.detail());
        assertFalse(apple.detail().contains("equipped"), apple.detail());
        assertFalse(apple.detail().contains("in use"), apple.detail());

        Line charge = find(report, "Combat", "Fire Charge");
        assertNotNull(charge, lines.toString());
        assertTrue(charge.detail().startsWith("×3"), charge.detail());

        Line sword = find(report, "Gear", "Diamond Sword");
        assertNotNull(sword, lines.toString());
        assertTrue(sword.detail().startsWith("×1"), sword.detail());
        assertTrue(find(report, "Gear", "Iron Armor") == null, "worn armour is not also carried: " + lines);
        assertNotNull(find(report, "Tools", "Shears"), lines.toString());
        assertTrue(report.resourceLine().contains("Emerald ×4"), report.resourceLine());
        Line emerald = find(report, "Resources", "Emerald");
        assertNotNull(emerald, lines.toString());
        assertTrue(emerald.detail().contains("picked up 4"), emerald.detail());
    }

    @Test
    void deathClearsLooseItemsButKeepsPermanentGearAndLaterLoot() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        Seen worn = armorAnd("minecraft:iron_sword", "minecraft:golden_apple");
        m.seePlayer("Sam", "Blue", worn, GearReader.read(worn, null), new Vec3(0, 70, 0), 20f, T0 + 500);
        m.apply(new Event.Upgrade("Sam", "Golden Apple"), T0 + 700);
        m.apply(new Event.Upgrade("Sam", "Golden Apple"), T0 + 800);
        m.apply(new Event.Upgrade("Sam", "Shears"), T0 + 1000);
        m.apply(new Event.Upgrade("Sam", "Wool"), T0 + 2000);
        m.apply(new Event.Pickup("Sam", "4 Emeralds"), T0 + 3000);
        m.apply(new Event.Pickup("Sam", "2 Diamonds"), T0 + 3500);
        m.apply(new Event.Kill("Sam", "Alex", "killed", false), T0 + 4000);
        m.apply(new Event.Upgrade("Sam", "Golden Apple"), T0 + 4500);
        m.apply(new Event.Upgrade("Sam", "Fire Charge"), T0 + 5000);
        m.apply(new Event.Pickup("Sam", "1 Emerald"), T0 + 5500);
        PlayerInventory.Report report = PlayerInventory.of(m.player("Sam"), T0 + 6000);
        assertNotNull(find(report, "Tools", "Shears"), report.lines().toString());
        assertNotNull(find(report, "Combat", "Fire Charge"), report.lines().toString());
        assertTrue(find(report, "Blocks", "Wool") == null, "wool before death is gone: " + report.lines());
        assertTrue(find(report, "Resources", "Diamond") == null, "diamonds before death are gone");
        Line emerald = find(report, "Resources", "Emerald");
        assertNotNull(emerald, report.lines().toString());
        assertTrue(emerald.detail().startsWith("×1"), emerald.detail());
        assertEquals("Emerald ×1", report.resourceLine());
        Line apple = find(report, "Combat", "Golden Apple");
        assertNotNull(apple, report.lines().toString());
        assertTrue(apple.detail().startsWith("×1"), "old hand apple was lost with the death: " + apple.detail());
        assertFalse(apple.detail().contains("in use"), apple.detail());
    }

    @Test
    void upgradedArmorAndSwordReplaceLowerTiers() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        m.apply(new Event.Upgrade("Sam", "Chainmail Armor"), T0 + 1000);
        m.apply(new Event.Upgrade("Sam", "Iron Armor"), T0 + 1200);
        m.apply(new Event.Upgrade("Sam", "Stone Sword"), T0 + 1400);
        m.apply(new Event.Upgrade("Sam", "Iron Sword"), T0 + 1600);
        Seen worn = armorAnd("minecraft:iron_sword", "");
        m.seePlayer("Sam", "Blue", worn, GearReader.read(worn, null), new Vec3(0, 70, 0), 20f, T0 + 2000);
        PlayerInventory.Report report = PlayerInventory.of(m.player("Sam"), T0 + 2500);
        assertTrue(report.lines().stream().noneMatch(l -> l.group().equals("Gear")),
                "current armour and sword are in use and old tiers are replaced: " + report.lines());
        m.apply(new Event.Upgrade("Sam", "Diamond Sword"), T0 + 3000);
        PlayerInventory.Report next = PlayerInventory.of(m.player("Sam"), T0 + 3500);
        Line upgrade = find(next, "Gear", "Diamond Sword");
        assertNotNull(upgrade, next.lines().toString());
        assertTrue(upgrade.detail().startsWith("×1"), upgrade.detail());
    }

    @Test
    void noResourcesAfterADeathThatClearedThem() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        m.apply(new Event.Pickup("Sam", "2 Emeralds"), T0 + 1000);
        m.apply(new Event.Kill("Sam", "Alex", "killed", false), T0 + 2000);
        PlayerInventory.Report report = PlayerInventory.of(m.player("Sam"), T0 + 3000);
        assertEquals("No resources left after last death", report.resourceLine());
        assertTrue(find(report, "Resources", "Emerald") == null);
    }

    @Test
    void toolsSeenInHandAreShownWithoutAPurchase() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        Seen worn = new Seen("", "", "", "", "minecraft:iron_pickaxe", "minecraft:shears", Map.of(), Map.of(),
                false);
        m.seePlayer("Sam", "Blue", worn, GearReader.read(worn, null), new Vec3(0, 70, 0), 20f, T0 + 1000);
        PlayerInventory.Report report = PlayerInventory.of(m.player("Sam"), T0 + 2000);
        Line pick = find(report, "Tools", "Iron Pickaxe");
        Line shears = find(report, "Tools", "Shears");
        assertNotNull(pick, report.lines().toString());
        assertNotNull(shears, report.lines().toString());
        assertTrue(pick.detail().contains("seen in hand"), pick.detail());
    }

    @Test
    void finalKillClearsTheCarriedGuess() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        Seen worn = armorAnd("minecraft:diamond_sword", "minecraft:fire_charge");
        m.seePlayer("Sam", "Blue", worn, GearReader.read(worn, null), new Vec3(0, 70, 0), 20f, T0 + 1000);
        m.apply(new Event.Upgrade("Sam", "Wool"), T0 + 1500);
        m.apply(new Event.Upgrade("Sam", "Fire Charge"), T0 + 1600);
        m.apply(new Event.Kill("Sam", "Alex", "killed", true), T0 + 2000);
        PlayerInventory.Report report = PlayerInventory.of(m.player("Sam"), T0 + 3000);
        assertTrue(report.lines().isEmpty(), report.lines().toString());
        assertEquals("Nothing carried · final kill", report.resourceLine());
    }

    @Test
    void pruningOldReceiptsDoesNotResurrectTotals() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        m.apply(new Event.Pickup("Sam", "3 Emeralds"), T0 + 1000);
        m.listed("Sam", "Blue", T0 + 6000);
        m.prune(T0 + 5000);
        PlayerInventory.Report report = PlayerInventory.of(m.player("Sam"), T0 + 7000);
        assertTrue(report.lines().isEmpty(), report.lines().toString());
        assertEquals("No inventory guess yet", report.resourceLine());
    }

    @Test
    void emptyPlayerHasNoLinesAndNoGuess() {
        PlayerIntel p = new PlayerIntel("Ghost");
        PlayerInventory.Report report = PlayerInventory.of(p, T0);
        assertTrue(report.lines().isEmpty());
        assertEquals("No inventory guess yet", report.resourceLine());
        assertTrue(report.counts().isEmpty());
        assertFalse(report.resourceLine().contains("Emerald"));
    }

    @Test
    void aDeathTakesTheSwordAndLeavesTheArmour() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        m.apply(new Event.Upgrade("Sam", "Diamond Sword"), T0 + 1000);
        m.apply(new Event.Upgrade("Sam", "Bow"), T0 + 1000);
        m.apply(new Event.Upgrade("Sam", "Diamond Armor"), T0 + 1000);
        Seen worn = armorAnd("minecraft:diamond_sword", "");
        m.seePlayer("Sam", "Blue", worn, GearReader.read(worn, null), new Vec3(0, 70, 0), 20f, T0 + 2000);
        m.apply(new Event.Kill("Sam", "Alex", "killed", false), T0 + 3000);
        PlayerInventory.Report report = PlayerInventory.of(m.player("Sam"), T0 + 4000);
        assertTrue(find(report, "Gear", "Diamond Sword") == null, report.lines().toString());
        assertTrue(find(report, "Gear", "Bow") == null, report.lines().toString());
        assertTrue(report.lines().stream().noneMatch(l -> l.group().equals("Held")), report.lines().toString());
        assertNotNull(find(report, "Gear", "Diamond Armor"), report.lines().toString());
        assertNotNull(find(report, "Equipped", "Iron Leggings"), report.lines().toString());
    }
}
