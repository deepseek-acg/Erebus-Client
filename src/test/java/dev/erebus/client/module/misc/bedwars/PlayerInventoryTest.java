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

/** The full known inventory and resource list for a player dossier. */
class PlayerInventoryTest {
    private static final long T0 = 1_000_000;

    private static TeamLine line(String text) {
        TeamLine l = BedwarsTexts.teamLine(text);
        assertNotNull(l, text);
        return l;
    }

    @Test
    void linesShowCurrentItemsSeenItemsAndResourceTotals() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        Seen worn = new Seen("minecraft:iron_helmet", "minecraft:iron_chestplate", "minecraft:iron_leggings",
                "minecraft:iron_boots", "minecraft:iron_sword", "minecraft:golden_apple",
                Map.of("minecraft:sharpness", 1), Map.of("minecraft:protection", 1), false);
        Gear gear = GearReader.read(worn, null);
        m.seePlayer("Sam", "Blue", worn, gear, new Vec3(0, 70, 0), 20f, T0 + 1000);
        m.apply(new Event.Pickup("Sam", "2 Emeralds"), T0 + 2000);
        m.apply(new Event.Pickup("Sam", "2 Emeralds"), T0 + 3000);
        m.apply(new Event.Upgrade("Sam", "Wool"), T0 + 4000);
        m.apply(new Event.Upgrade("Sam", "Diamond Sword"), T0 + 5000);
        PlayerInventory.Report report = PlayerInventory.of(m.player("Sam"), T0 + 6000);
        List<Line> lines = report.lines();
        assertTrue(lines.stream().anyMatch(l -> l.group().equals("Equipped") && l.label().equals("Iron Helmet")
                && l.iconId().equals("minecraft:iron_helmet")), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.group().equals("Held") && l.label().equals("Golden Apple")),
                lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.group().equals("Held") && l.label().equals("Iron Sword")),
                lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.group().equals("Seen") && l.label().equals("Iron Helmet")),
                lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.group().equals("Picked up") && l.label().equals("Emerald")
                && l.detail().contains("×4")), lines.toString());
        // two different items make the list complete and the latest loot stays visible
        assertTrue(lines.stream().anyMatch(l -> l.group().equals("Bought") && l.label().equals("Wool")
                && l.detail().contains("×1")), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.group().equals("Bought") && l.label().equals("Diamond Sword")),
                lines.toString());
        assertTrue(report.resourceLine().contains("Emerald ×4"), report.resourceLine());
        assertEquals(4, report.counts().getOrDefault("Equipped", 0));
        assertEquals(2, report.counts().getOrDefault("Held", 0));
        assertTrue(report.counts().getOrDefault("Seen", 0) >= 6, report.counts().toString());
    }

    @Test
    void finalKillKeepsHistoryButClearsEquippedLines() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        Seen worn = new Seen("", "", "minecraft:iron_leggings", "minecraft:iron_boots", "minecraft:diamond_sword",
                "minecraft:fire_charge", Map.of(), Map.of(), false);
        m.seePlayer("Sam", "Blue", worn, GearReader.read(worn, null), new Vec3(0, 70, 0), 20f, T0 + 1000);
        m.apply(new Event.Kill("Sam", "Alex", "killed", true), T0 + 2000);
        PlayerInventory.Report report = PlayerInventory.of(m.player("Sam"), T0 + 3000);
        assertFalse(report.lines().stream().anyMatch(l -> l.group().equals("Equipped")), report.lines().toString());
        assertFalse(report.lines().stream().anyMatch(l -> l.group().equals("Held")), report.lines().toString());
        assertTrue(report.lines().stream().anyMatch(l -> l.group().equals("Seen") && l.label().equals("Diamond Sword")),
                report.lines().toString());
        assertTrue(report.lines().stream().anyMatch(l -> l.label().equals("Fire Charge")), report.lines().toString());
    }

    @Test
    void emptyPlayerHasNoLinesAndNoResources() {
        PlayerIntel p = new PlayerIntel("Ghost");
        PlayerInventory.Report report = PlayerInventory.of(p, T0);
        assertTrue(report.lines().isEmpty());
        assertEquals("No equipment, items or pickups seen yet", report.resourceLine());
        assertTrue(report.counts().isEmpty());
    }
}
