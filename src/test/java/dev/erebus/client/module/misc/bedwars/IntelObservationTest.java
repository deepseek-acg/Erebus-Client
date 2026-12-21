package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Event;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.TeamLine;
import dev.erebus.client.module.misc.bedwars.GearReader.Gear;
import dev.erebus.client.module.misc.bedwars.GearReader.Seen;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** What the board can gather from watching and chat beyond the first sheet: items, purchases, stats and generators. */
class IntelObservationTest {
    private static final long T0 = 10_000;

    private static TeamLine line(String text) {
        TeamLine l = BedwarsTexts.teamLine(text);
        assertNotNull(l, text);
        return l;
    }

    private static Seen seen(String helmet, String chest, String legs, String boots, String main, String off) {
        return new Seen(helmet, chest, legs, boots, main, off, Map.of("minecraft:sharpness", 1),
                Map.of("minecraft:protection", 1), false);
    }

    @Test
    void teamGetsColourAndListedPlayersJoinIt() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        assertEquals(TeamColors.of("Red"), m.team("Red").color);
        m.listed("Sam", "Red", T0 + 100);
        m.listed("Alex", "Red", T0 + 100);
        PlayerIntel sam = m.player("Sam");
        assertNotNull(sam);
        assertEquals("Red", sam.team);
        assertTrue(m.team("Red").players.containsKey("Sam"));
        assertTrue(sam.listed.value());
        assertNull(sam.life, "a tab-list name is not an in-world sighting");
        assertEquals(T0 + 100, sam.lastSeen());
    }

    @Test
    void exactGearAndHeldItemsAreKeptWithAge() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        Seen worn = seen("minecraft:iron_helmet", "minecraft:iron_chestplate", "minecraft:iron_leggings",
                "minecraft:iron_boots", "minecraft:diamond_sword", "minecraft:fire_charge");
        Gear gear = GearReader.read(worn, null);
        m.seePlayer("Sam", "Red", worn, gear, new Vec3(4, 70, 8), 90f, 15.5f, T0 + 5_000);
        PlayerIntel sam = m.player("Sam");
        assertEquals(worn, sam.worn.value());
        assertEquals(90f, sam.yaw.value());
        assertEquals(new Vec3(4, 70, 8), sam.pos.value());
        assertTrue(sam.seen.containsKey("Diamond Sword"));
        assertTrue(sam.seen.containsKey("Fire Charge"));
        assertTrue(sam.seen.containsKey("Iron Chestplate"));
        assertEquals(T0 + 5_000, sam.seen.get("Diamond Sword").seenAt());
        // gear upgrades are inferred into team upgrades as before
        assertTrue(m.team("Red").upgrades.containsKey("Sharpened Swords"));
        assertTrue(m.team("Red").upgrades.containsKey("Reinforced Armor 1"));
    }

    @Test
    void purchasesAndPickupsAreRecordedPerPlayer() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        m.listed("Sam", "Red", T0);
        m.apply(new Event.Upgrade("Sam", "Sharpened Swords"), T0 + 1_000);
        m.apply(new Event.Upgrade("Sam", "Fire Charge"), T0 + 2_000);
        m.apply(new Event.Pickup("Sam", "2 Emeralds"), T0 + 3_000);
        PlayerIntel sam = m.player("Sam");
        assertTrue(sam.bought.containsKey("Sharpened Swords"));
        assertTrue(sam.bought.containsKey("Fire Charge"));
        assertTrue(m.team("Red").upgrades.containsKey("Sharpened Swords"));
        assertFalse(m.team("Red").upgrades.containsKey("Fire Charge"), "shop items are not team upgrades");
        assertEquals("2 Emeralds", sam.collected.get("2 Emeralds").value());
        // a purchase by someone not yet seen still goes on the record, without inventing a team
        m.apply(new Event.Upgrade("Stranger", "Wool"), T0 + 4_000);
        assertTrue(m.player("Stranger").bought.containsKey("Wool"));
        assertNull(m.player("Stranger").team);
    }

    @Test
    void killsDeathsBedsAndTrapsBuildAPlayerRecord() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Red", T0);
        m.listed("Alex", "Blue", T0);
        m.apply(new Event.Kill("Sam", "Alex", "fireball", false), T0 + 1_000);
        assertEquals(1, m.player("Alex").kills);
        assertEquals(1, m.player("Sam").deaths);
        assertEquals("fireball", m.player("Sam").lastDeathCause);
        m.apply(new Event.Kill("Sam", "Alex", "killed", true), T0 + 2_000);
        assertEquals(1, m.player("Alex").finals);
        assertEquals(2, m.player("Sam").deaths);
        m.apply(new Event.BedBroken("Blue", "Alex"), T0 + 3_000);
        assertEquals(1, m.player("Alex").bedBreaks);
        m.apply(new Event.Trap("Alarm trap", "Sam", "Red"), T0 + 4_000);
        assertEquals(1, m.player("Sam").trapsTriggered);
        // final death clears carried items but keeps what was bought and seen
        PlayerIntel sam = m.player("Sam");
        assertNull(sam.gear);
        assertNull(sam.worn);
        assertTrue(sam.life.value() == PlayerIntel.Life.FINAL);
    }

    @Test
    void generatorsKeepPositionsAndUpdatePerStand() {
        IntelModel m = new IntelModel();
        BlockPos a = new BlockPos(10, 64, 20);
        BlockPos b = new BlockPos(-40, 70, 80);
        m.seeGenerator(new BedwarsTexts.Hologram("Diamond", 2, 30), a, T0);
        m.seeGenerator(new BedwarsTexts.Hologram("Diamond", 2, 18), b, T0);
        m.seeGenerator(new BedwarsTexts.Hologram("Emerald", 1, 45), new BlockPos(0, 64, 0), T0);
        assertEquals(3, m.generators.size(), "two diamond generators and one emerald stay separate");
        GeneratorIntel first = m.generators.values().stream()
                .filter(g -> g.type.equals("Diamond") && g.pos.equals(a)).findFirst().orElseThrow();
        assertEquals(30, first.seconds);
        assertEquals(2, first.tier);
        // a second reading of the same stand updates it instead of adding another
        m.seeGenerator(new BedwarsTexts.Hologram("Diamond", 2, 25), a, T0 + 5_000);
        assertEquals(3, m.generators.size());
        assertEquals(25, first.seconds);
        assertEquals(T0 + 5_000, first.seenAt);
        assertEquals(20, first.remaining(T0 + 10_000));
        m.reset();
        assertTrue(m.generators.isEmpty());
    }

    @Test
    void pickupChatNeedsAKnownPlayer() {
        var picked = (Event.Pickup) BedwarsTexts.chat("&aSam picked up &b2 Emeralds&a.", Set.of("Sam", "Alex"));
        assertEquals("Sam", picked.player());
        assertEquals("2 Emeralds", picked.item());
        var collected = (Event.Pickup) BedwarsTexts.chat("Alex collected 1 Diamond", Set.of("Sam", "Alex"));
        assertEquals("Alex", collected.player());
        assertEquals("1 Diamond", collected.item());
        assertNull(BedwarsTexts.chat("You found a bug", Set.of("Sam", "Alex")),
                "unknown first word is not a pickup");
    }

    @Test
    void itemNamesAndIdsAreReadable() {
        assertEquals("Diamond Sword", GearReader.itemName("minecraft:diamond_sword"));
        assertEquals("Fire Charge", GearReader.itemName("minecraft:fire_charge"));
        assertEquals("Iron Golem Spawn Egg", GearReader.itemName("minecraft:iron_golem_spawn_egg"));
        assertEquals("?", GearReader.itemName(""));
        Seen worn = seen("minecraft:iron_helmet", "", "minecraft:iron_leggings", "minecraft:iron_boots",
                "minecraft:iron_sword", "minecraft:fire_charge");
        assertEquals(List.of("minecraft:iron_helmet", "minecraft:iron_leggings", "minecraft:iron_boots",
                "minecraft:iron_sword", "minecraft:fire_charge"), GearReader.itemIds(worn));
        assertEquals("iron", GearReader.armourName(2));
        assertEquals("diamond sword", GearReader.swordName(3));
    }

    @Test
    void finalKillIsNotUndoneByALateSighting() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Red", T0);
        m.listed("Alex", "Blue", T0);
        Seen worn = seen("minecraft:iron_helmet", "minecraft:iron_chestplate", "minecraft:iron_leggings",
                "minecraft:iron_boots", "minecraft:iron_sword", "");
        Gear gear = GearReader.read(worn, null);
        Vec3 pos = new Vec3(3, 70, 4);
        m.seePlayer("Alex", "Blue", worn, gear, pos, 0f, 20f, T0 + 1_000);
        m.apply(new Event.Kill("Alex", "Sam", "killed", true), T0 + 2_000);
        assertEquals(PlayerIntel.Life.FINAL, m.player("Alex").life.value());
        m.seePlayer("Alex", "Blue", worn, gear, pos, 0f, 20f, T0 + 3_000);
        assertEquals(PlayerIntel.Life.FINAL, m.player("Alex").life.value(), "a final kill stays final");
        assertNull(m.player("Alex").gear, "late sighting must not restore the dead player's gear");
        assertEquals(pos, m.player("Alex").pos.value(), "last known position is kept for the map");
        assertTrue(m.player("Alex").seen.containsKey("Iron Sword"), "seen items stay in the dossier history");
    }

    @Test
    void generatorTierChatLiftsMappedGeneratorsAndOldHologramsDoNotLowerIt() {
        IntelModel m = new IntelModel();
        BlockPos a = new BlockPos(10, 64, 20);
        BlockPos b = new BlockPos(-40, 70, 80);
        BlockPos emerald = new BlockPos(0, 64, 0);
        m.seeGenerator(new BedwarsTexts.Hologram("Diamond", 1, 30), a, T0);
        m.seeGenerator(new BedwarsTexts.Hologram("Diamond", 1, 25), b, T0);
        m.seeGenerator(new BedwarsTexts.Hologram("Emerald", 2, 40), emerald, T0);
        m.apply(new Event.GeneratorTier("Diamond", 2), T0 + 1_000);
        for (GeneratorIntel g : m.generators.values()) {
            assertEquals(2, g.tier, g.type + " generator tier");
        }
        m.seeGenerator(new BedwarsTexts.Hologram("Diamond", 1, 20), a, T0 + 2_000);
        GeneratorIntel first = m.generators.values().stream()
                .filter(g -> g.type.equals("Diamond") && g.pos.equals(a)).findFirst().orElseThrow();
        assertEquals(2, first.tier, "a lagging tier I hologram must not lower the tier chat announced");
        assertEquals(20, first.seconds, "the countdown still updates from the hologram");
    }

    @Test
    void pruneDropsOldGeneratorsAndKeepsFreshListings() {
        IntelModel m = new IntelModel();
        BlockPos pos = new BlockPos(5, 64, 5);
        m.seeGenerator(new BedwarsTexts.Hologram("Emerald", 1, 40), pos, T0);
        m.seeGenerator(new BedwarsTexts.Hologram("Diamond", 1, 40), new BlockPos(9, 64, 9), T0 + 50_000);
        m.listed("Sam", "Red", T0 + 50_000);
        m.prune(T0 + 10_000);
        assertEquals(1, m.generators.size());
        assertEquals("Diamond", m.generators.values().iterator().next().type);
        assertNotNull(m.player("Sam"), "a fresh tab-list listing keeps the player");
        m.apply(new Event.Upgrade("Buyer", "Wool"), T0 + 50_000);
        m.prune(T0 + 10_000);
        assertNotNull(m.player("Buyer"), "a fresh purchase keeps the player");
        assertTrue(m.player("Buyer").bought.containsKey("Wool"));
    }
}
