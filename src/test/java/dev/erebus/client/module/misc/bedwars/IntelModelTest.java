package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Event;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.NextEvent;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Status;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.TeamLine;
import dev.erebus.client.module.misc.bedwars.GearReader.Gear;
import dev.erebus.client.module.misc.bedwars.GearReader.Seen;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class IntelModelTest {
    private static TeamLine line(String text) {
        TeamLine l = BedwarsTexts.teamLine(text);
        assertNotNull(l, text);
        return l;
    }

    private static Gear ironGear() {
        return GearReader.read(new Seen("", "", "minecraft:iron_leggings", "minecraft:iron_boots",
                "minecraft:iron_sword", "", Map.of(), Map.of(), false), null);
    }

    @Test
    void sidebarSetsBedStates() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.apply(line("&9B&f Blue: &a3"), 1000);
        m.apply(line("&aG&f Green: &c&l✘&7 YOU"), 1000);
        assertEquals(3, m.teams().size());
        TeamIntel red = m.team("Red");
        assertNotNull(red);
        assertEquals(Status.BED, red.bed.value());
        assertEquals(1000, red.bed.seenAt());
        assertEquals("R", red.letter);
        TeamIntel blue = m.team("Blue");
        assertEquals(Status.NO_BED, blue.bed.value());
        assertEquals(3, blue.playersLeft);
        TeamIntel green = m.team("Green");
        assertEquals(Status.OUT, green.bed.value());
        assertTrue(green.yours);
        // the line again with a new state updates the same team
        m.apply(line("&cR&f Red: &a2"), 5000);
        assertEquals(Status.NO_BED, m.team("Red").bed.value());
        assertEquals(2, m.team("Red").playersLeft);
        assertEquals(5000, m.team("Red").bed.seenAt());
    }

    @Test
    void bedBrokenRecordsWhoAndWhen() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.apply(new Event.BedBroken("Red", "Steve"), 2000);
        TeamIntel red = m.team("Red");
        assertEquals(Status.NO_BED, red.bed.value());
        assertEquals("Steve", red.brokenBy);
        assertEquals(2000, red.brokenAt);
        assertEquals(0, red.playersLeft);
        assertEquals(1, m.recent(5).size());
        // "Your bed" goes to your team
        IntelModel mine = new IntelModel();
        mine.apply(line("&aG&f Green: &a&l✓&7 YOU"), 1000);
        mine.apply(new Event.BedBroken(null, "Alex"), 3000);
        assertEquals("Alex", mine.team("Green").brokenBy);
        assertEquals(3000, mine.team("Green").brokenAt);
    }

    @Test
    void finalKillMarksFinal() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.seePlayer("Sam", "Red", ironGear(), new Vec3(0, 64, 0), 20f, 1000);
        m.apply(new Event.Kill("Sam", "Alex", "killed", true), 4000);
        PlayerIntel sam = m.player("Sam");
        assertEquals(PlayerIntel.Life.FINAL, sam.life.value());
        assertEquals(4000, sam.life.seenAt());
        assertNull(sam.gear, "a final death clears the gear they carried");
        PlayerIntel alex = m.player("Alex");
        assertNotNull(alex);
        assertEquals(1, alex.finals);
        assertEquals(0, alex.kills);
    }

    @Test
    void regularKillWithBedRespawns() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.seePlayer("Sam", "Red", ironGear(), new Vec3(0, 64, 0), 20f, 1000);
        m.apply(new Event.Kill("Sam", "Alex", "void", false), 2000);
        assertEquals(PlayerIntel.Life.RESPAWNING, m.player("Sam").life.value());
        assertEquals(1, m.player("Alex").kills);
        assertEquals(0, m.player("Alex").finals);
        // the bed gone: a kill without FINAL leaves them dead
        m.apply(line("&cR&f Red: &a3"), 2500);
        m.apply(new Event.Kill("Sam", "Alex", "void", false), 3000);
        assertEquals(PlayerIntel.Life.DEAD, m.player("Sam").life.value());
    }

    @Test
    void teamOutFinalsAll() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.seePlayer("Sam", "Red", ironGear(), new Vec3(0, 64, 0), 20f, 1000);
        m.seePlayer("Alex", "Red", ironGear(), new Vec3(1, 64, 0), 20f, 1000);
        assertEquals(2, m.team("Red").players.size());
        m.apply(new Event.TeamOut("Red"), 9000);
        assertEquals(Status.OUT, m.team("Red").bed.value());
        assertEquals(PlayerIntel.Life.FINAL, m.player("Sam").life.value());
        assertEquals(PlayerIntel.Life.FINAL, m.player("Alex").life.value());
        assertEquals(9000, m.player("Sam").life.seenAt());
    }

    @Test
    void staleFactsKeepAge() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 0);
        Gear gear = ironGear();
        m.seePlayer("Sam", "Red", gear, new Vec3(0, 64, 0), 20f, 0);
        // three minutes with nothing seen of Sam: the gear is still their gear, with its age
        PlayerIntel sam = m.player("Sam");
        assertNotNull(sam.gear);
        assertEquals(gear, sam.gear.value());
        assertEquals(0, sam.gear.seenAt());
        assertEquals("3 min ago", sam.gear.age(180_000));
        assertEquals("3 min ago", sam.life.age(180_000));
        assertEquals(0, sam.pos.seenAt());
        // and seeing them again refreshes the fact
        m.seePlayer("Sam", "Red", gear, new Vec3(5, 64, 5), 12f, 181_000);
        assertEquals("now", sam.gear.age(181_000));
        assertEquals(12f, sam.health.value());
    }

    @Test
    void ageText() {
        Fact<String> f = new Fact<>("x", 10_000);
        assertEquals("now", f.age(10_500));
        assertEquals("now", f.age(11_900));
        assertEquals("2 s ago", f.age(12_000));
        assertEquals("12 s ago", f.age(22_000));
        assertEquals("1 min ago", f.age(70_000));
    }

    @Test
    void worldChangeResets() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.seePlayer("Sam", "Red", ironGear(), new Vec3(0, 64, 0), 20f, 1000);
        m.seeBed("Red", new BlockPos(5, 64, 5), new BedDefence.Layers(List.of(), List.of()), 1000);
        m.apply(new Event.BedBroken("Red", "Alex"), 1500);
        m.setNextEvent(new NextEvent("Diamond II", 100), 1500);
        m.setHologram(new BedwarsTexts.Hologram("Diamond", 2, 30), 1500);
        assertTrue(m.teams().size() > 0);
        assertTrue(m.recent(10).size() > 0);
        m.reset();
        assertTrue(m.teams().isEmpty());
        assertTrue(m.recent(10).isEmpty());
        assertNull(m.player("Sam"));
        assertNull(m.team("Red"));
        assertNull(m.nextEvent);
        assertTrue(m.holograms.isEmpty());
        assertEquals(0, m.sidebarSeenAt);
        // the next match starts clean
        m.apply(line("&9B&f Blue: &a&l✓&7 YOU"), 99_000);
        assertEquals(1, m.teams().size());
        assertEquals("Blue", m.teams().get(0).name);
        assertNull(m.player("Sam"));
    }

    @Test
    void yoursFirst() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.apply(line("&9B&f Blue: &a&l✓"), 1000);
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), 1000);
        m.apply(line("&eY&f Yellow: &a&l✓"), 1000);
        List<TeamIntel> teams = m.teams();
        assertEquals(List.of("Green", "Red", "Blue", "Yellow"), teams.stream().map(t -> t.name).toList());
        m.apply(line("&9B&f Blue: &a&l✓&7 YOU"), 2000);
        assertEquals(List.of("Blue", "Red", "Green", "Yellow"), m.teams().stream().map(t -> t.name).toList());
    }

    @Test
    void upgradesBedAndHologram() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.seePlayer("Sam", "Red", ironGear(), new Vec3(0, 64, 0), 20f, 1000);
        m.apply(new Event.Upgrade("Sam", "Sharpened Swords"), 2000);
        assertTrue(m.team("Red").upgrades.containsKey("Sharpened Swords"));
        assertEquals(2000, m.team("Red").upgrades.get("Sharpened Swords").seenAt());
        m.seeBed("Red", new BlockPos(3, 70, -2), new BedDefence.Layers(List.of(), List.of()), 2500);
        TeamIntel red = m.team("Red");
        assertEquals(new BlockPos(3, 70, -2), red.bedPos.value());
        assertEquals(2500, red.defence.seenAt());
        assertTrue(red.bedAlive());
        // an unknown team's bed is not invented
        m.seeBed("Purple", new BlockPos(0, 0, 0), new BedDefence.Layers(List.of(), List.of()), 3000);
        assertNull(m.team("Purple"));
        assertEquals(Set.of("Sharpened Swords"), red.upgrades.keySet());
    }

    private static Seen holding(String main, String off, Map<String, Integer> sword) {
        return new Seen("minecraft:leather_helmet", "minecraft:leather_chestplate", "minecraft:iron_leggings",
                "minecraft:iron_boots", main, off, sword, Map.of("minecraft:protection", 2), true);
    }

    private static void see(IntelModel m, String name, Seen worn, long now) {
        PlayerIntel old = m.player(name);
        Gear before = old == null || old.gear == null ? null : old.gear.value();
        m.seePlayer(name, "Red", worn, GearReader.read(worn, before), new Vec3(0, 64, 0), 20f, now);
    }

    @Test
    void aDeathLeavesOnlyWhatBedWarsKeeps() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        Map<String, Integer> sharp = Map.of("minecraft:sharpness", 1);
        see(m, "Sam", holding("minecraft:diamond_sword", "minecraft:fire_charge", sharp), 1000);
        see(m, "Sam", holding("minecraft:shears", "minecraft:tnt", Map.of()), 1500);
        see(m, "Sam", holding("minecraft:diamond_pickaxe", "", Map.of()), 2000);
        PlayerIntel sam = m.player("Sam");
        assertEquals(3, sam.gear.value().sword());
        assertEquals(Set.of("fire charge", "tnt"), sam.gear.value().specials());

        m.apply(new Event.Kill("Sam", "Alex", "killed", false), 4000);
        // a pickaxe comes back a tier lower: what they have now is not known
        assertEquals(new Gear(2, 0, Set.of("shears"), Set.of(), 1, 2, false), sam.gear.value());
        assertEquals(2000, sam.gear.seenAt(), "a death is no sighting");
        assertEquals("", sam.worn.value().mainHand());
        assertEquals("", sam.worn.value().offHand());
        assertEquals("minecraft:iron_leggings", sam.worn.value().legs());

        // back with the wooden sword: the old one does not return
        see(m, "Sam", holding("minecraft:wooden_sword", "", sharp), 10_000);
        assertEquals(0, sam.gear.value().sword());
        assertEquals(Set.of(), sam.gear.value().specials());
        assertEquals(PlayerIntel.Life.ALIVE, sam.life.value());
    }

    @Test
    void theBodyStillStandingAfterTheDeathLineIsNoSighting() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        Seen armed = holding("minecraft:diamond_sword", "", Map.of());
        see(m, "Sam", armed, 1000);
        m.apply(new Event.Kill("Sam", null, "died", false), 4000);
        // the chat line is there before the entity's own packets are
        see(m, "Sam", armed, 4050);
        assertEquals(0, m.player("Sam").gear.value().sword());
        assertEquals(PlayerIntel.Life.RESPAWNING, m.player("Sam").life.value());
        see(m, "Sam", holding("minecraft:stone_sword", "", Map.of()), 9000);
        assertEquals(1, m.player("Sam").gear.value().sword());
    }

    @Test
    void aDisconnectInAFightCountsAsAKill() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.listed("Sam", "Red", 1000);
        m.apply(new Event.Kill("Sam", "Alex", "disconnected", false), 2000);
        assertEquals(1, m.player("Alex").kills);
        assertEquals(PlayerIntel.Life.DEAD, m.player("Sam").life.value(), "nobody respawns while offline");
        m.apply(new Event.Kill("Sam", "Alex", "disconnected", true), 3000);
        assertEquals(1, m.player("Alex").finals);
        assertEquals(PlayerIntel.Life.FINAL, m.player("Sam").life.value());
    }

    @Test
    void aFinalKillIsNeverForgotten() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a2"), 1000);
        m.listed("Sam", "Red", 1000);
        m.listed("Alex", "Red", 1000);
        m.apply(new Event.Kill("Sam", "Alex", "killed", true), 2000);
        m.listed("Sam", "Red", 400_000); // a spectator stays in the tab list
        m.prune(300_000);
        assertEquals(PlayerIntel.Life.FINAL, m.player("Sam").life.value());
        // and one who left it is still out when they come back
        m.prune(500_000);
        m.listed("Sam", "Red", 600_000);
        assertEquals(PlayerIntel.Life.FINAL, m.player("Sam").life.value());
        assertTrue(m.team("Red").players.containsKey("Sam"));
        assertNull(m.player("Alex"), "others are forgotten as before");
    }

    @Test
    void anUpgradeIsOneEntryWhateverItsLevelAndSource() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.listed("Sam", "Red", 1000);
        m.seePlayer("Sam", "Red", new Gear(2, 1, Set.of(), Set.of(), 1, 1, false), new Vec3(0, 64, 0), 20f, 1500);
        m.apply(new Event.Upgrade("Sam", "Sharpened Swords"), 2000);
        m.apply(new Event.Upgrade("Sam", "Reinforced Armor I"), 2000);
        m.apply(new Event.Upgrade("Sam", "Reinforced Armor II"), 3000);
        m.seePlayer("Sam", "Red", new Gear(2, 1, Set.of(), Set.of(), 1, 2, false), new Vec3(0, 64, 0), 20f, 4000);
        assertEquals(Set.of("Sharpened Swords", "Reinforced Armor II"), m.team("Red").upgrades.keySet());
        assertEquals(4000, m.team("Red").upgrades.get("Reinforced Armor II").seenAt());
        // a teammate still in the lower level does not take it back
        m.seePlayer("Alex", "Red", new Gear(2, 1, Set.of(), Set.of(), 0, 1, false), new Vec3(0, 64, 0), 20f, 5000);
        assertEquals(Set.of("Sharpened Swords", "Reinforced Armor II"), m.team("Red").upgrades.keySet());
        // the forge has a name for each level, a trap is something else
        for (String name : new String[]{"Iron Forge", "Golden Forge", "Emerald Forge", "Molten Forge",
                "Maniac Miner I", "Maniac Miner II", "Alarm Trap", "Miner Fatigue Trap"}) {
            m.apply(new Event.Upgrade("Sam", name), 6000);
        }
        assertEquals(Set.of("Sharpened Swords", "Reinforced Armor II", "Molten Forge", "Maniac Miner II",
                "Alarm Trap", "Miner Fatigue Trap"), m.team("Red").upgrades.keySet());
    }

    @Test
    void onlyTeamsOfTheSidebarGoOut() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), 1000);
        m.apply(new Event.TeamOut("Steve: red"), 2000);
        assertEquals(1, m.teams().size());
        assertTrue(m.recent(5).isEmpty());
        m.apply(new Event.TeamOut("RED"), 3000);
        assertEquals(Status.OUT, m.team("Red").bed.value());
    }
}
