package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Event;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.TeamLine;
import dev.erebus.client.module.misc.bedwars.GearReader.Gear;
import dev.erebus.client.module.misc.bedwars.GearReader.Seen;
import dev.erebus.client.module.misc.bedwars.PlayerSkill.Assessment;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** Skill estimates and habits come from observed facts and say how much was seen. */
class PlayerSkillTest {
    private static final long T0 = 1_000_000;
    private static final long NOW = T0 + 300_000;

    private static TeamLine line(String text) {
        TeamLine l = BedwarsTexts.teamLine(text);
        assertNotNull(l, text);
        return l;
    }

    private static IntelModel match(String team) {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", team, T0);
        return m;
    }

    private static Seen seen(String main, String off, String legs, String boots) {
        Map<String, Integer> me = main.endsWith("_sword") ? Map.of("minecraft:sharpness", 1) : Map.of();
        Map<String, Integer> ae = legs.isEmpty() ? Map.of() : Map.of("minecraft:protection", 2);
        return new Seen("", "", legs, boots, main, off, me, ae, false);
    }

    private static void walk(IntelModel m, String name, long from, double blocksPerSec, int samples,
                             boolean crouching, boolean sprinting) {
        double x = 0;
        for (int i = 0; i < samples; i++) {
            long a = from + i * 500L;
            long b = a + 500L;
            double nx = x + blocksPerSec * 0.5;
            m.observeMovement(name, new Vec3(x, 70, 0), a, new Vec3(nx, 70, 0), b, crouching, sprinting);
            x = nx;
        }
    }

    @Test
    void unknownPlayerStaysLowConfidenceAndHasNoHabits() {
        IntelModel m = match("Blue");
        Assessment s = PlayerSkill.assess(m.player("Sam"), NOW);
        assertTrue(s.confidence() < 0.2, "confidence " + s.confidence());
        assertEquals(40, s.overall());
        assertEquals("Low sample", s.tier());
        assertTrue(s.habits().isEmpty());
        assertFalse(s.bridging().known());
        assertFalse(s.fighting().known());
    }

    @Test
    void fighterScoresHigherThanFrequentLoser() {
        IntelModel m = match("Blue");
        m.listed("Alex", "Blue", T0);
        Gear diamond = GearReader.read(seen("minecraft:diamond_sword", "minecraft:fire_charge",
                "minecraft:diamond_leggings", "minecraft:diamond_boots"), null);
        m.seePlayer("Sam", "Blue", diamond, new Vec3(10, 70, 10), 18f, T0 + 10_000);
        m.seePlayer("Alex", "Blue", diamond, new Vec3(12, 70, 10), 18f, T0 + 10_000);
        m.apply(new Event.Kill("Enemy1", "Sam", "killed", false), T0 + 20_000);
        m.apply(new Event.Kill("Enemy2", "Sam", "fireball", false), T0 + 30_000);
        m.apply(new Event.Kill("Enemy3", "Sam", "knock", true), T0 + 40_000);
        m.apply(new Event.Kill("Enemy4", "Sam", "killed", true), T0 + 45_000);
        for (int i = 0; i < 4; i++) {
            m.apply(new Event.Kill("Alex", "Enemy1", "killed", i == 3), T0 + 50_000 + i * 1000L);
        }
        Assessment sam = PlayerSkill.assess(m.player("Sam"), NOW);
        Assessment alex = PlayerSkill.assess(m.player("Alex"), NOW);
        assertTrue(sam.fighting().score() > 80, "Sam fight " + sam.fighting().score());
        assertTrue(alex.fighting().score() < 30, "Alex fight " + alex.fighting().score());
        assertTrue(sam.fighting().known() && alex.fighting().known());
        assertTrue(sam.overall() > alex.overall(), sam.overall() + " vs " + alex.overall());
        assertTrue(hasHabit(sam, "Fireball user"), sam.habits().toString());
        assertTrue(hasHabit(sam, "Void knocker"), sam.habits().toString());
        assertTrue(sam.evidence().stream().anyMatch(e -> e.contains("2 FK")), sam.evidence().toString());
    }

    @Test
    void bridgingUsesCrouchMovingSpeedAndIgnoresTeleports() {
        IntelModel m = match("Blue");
        m.listed("Fast", "Blue", T0);
        m.listed("Slow", "Blue", T0);
        walk(m, "Fast", T0, 5.2, 8, true, false);
        walk(m, "Slow", T0, 1.4, 8, true, false);
        // a huge jump is a teleport or pearl: it must not count as fast bridging
        m.observeMovement("Slow", new Vec3(0, 70, 0), T0 + 5_000, new Vec3(90, 70, 0), T0 + 5_500,
                true, false);
        Assessment fast = PlayerSkill.assess(m.player("Fast"), NOW);
        Assessment slow = PlayerSkill.assess(m.player("Slow"), NOW);
        assertTrue(fast.bridging().known() && slow.bridging().known());
        assertTrue(fast.bridging().score() > 80, "fast " + fast.bridging().score());
        assertTrue(slow.bridging().score() < 50, "slow " + slow.bridging().score());
        assertTrue(hasHabit(fast, "Fast bridger"), fast.habits().toString());
        assertTrue(fast.bridgingText().contains("blocks/s"), fast.bridgingText());
        assertEquals(8, m.player("Fast").bridgeSamples);
    }

    @Test
    void gatheringCountsPickupsPurchasesAndStacksRepeatedPickups() {
        IntelModel m = match("Blue");
        m.listed("Sam", "Blue", T0);
        m.seePlayer("Sam", "Blue", null, new Vec3(0, 70, 0), 20f, T0);
        m.apply(new Event.Pickup("Sam", "2 Emeralds"), T0 + 1000);
        m.apply(new Event.Pickup("Sam", "2 Emeralds"), T0 + 2000);
        m.apply(new Event.Pickup("Sam", "4 Iron"), T0 + 3000);
        m.apply(new Event.Pickup("Sam", "1 Diamond"), T0 + 4000);
        m.apply(new Event.Upgrade("Sam", "Fire Charge"), T0 + 5000);
        m.apply(new Event.Upgrade("Sam", "Wool"), T0 + 6000);
        m.apply(new Event.Upgrade("Sam", "Iron Sword"), T0 + 7000);
        m.apply(new Event.Upgrade("Sam", "Iron Armor"), T0 + 8000);
        m.apply(new Event.Upgrade("Sam", "Fire Charge"), T0 + 9000);
        PlayerIntel sam = m.player("Sam");
        assertEquals(4, sam.collectedTotals.get("Emerald"));
        assertEquals(4, sam.collectedTotals.get("Iron"));
        assertEquals(1, sam.collectedTotals.get("Diamond"));
        assertEquals(2, sam.boughtTotals.get("Fire Charge"));
        assertEquals(5, sam.boughtTotals.values().stream().mapToInt(Integer::intValue).sum());
        Assessment s = PlayerSkill.assess(sam, NOW);
        assertTrue(s.gathering().score() >= 60, "gather " + s.gathering().score());
        assertTrue(s.gathering().known());
        assertTrue(s.habits().stream().anyMatch(h -> h.contains("gatherer") || h.contains("collector")),
                s.habits().toString());
        assertTrue(s.evidence().stream().anyMatch(e -> e.contains("Gather")), s.evidence().toString());
    }

    @Test
    void habitsCoverBedBreaksDefendingAndVoidDeaths() {
        IntelModel m = match("Blue");
        m.listed("Sam", "Blue", T0);
        m.seeBed("Blue", new BlockPos(5, 70, 5), new BedDefence.Layers(java.util.List.of(), java.util.List.of()),
                T0);
        for (int i = 0; i < 6; i++) {
            m.seePlayer("Sam", "Blue", (Gear) null, new Vec3(6 + i * 0.2, 70, 6), 20f,
                    T0 + 1000 + i * 500L);
        }
        m.apply(new Event.BedBroken("Red", "Sam"), T0 + 10_000);
        m.apply(new Event.BedBroken("Yellow", "Sam"), T0 + 11_000);
        m.apply(new Event.Kill("Sam", null, "void", false), T0 + 12_000);
        m.apply(new Event.Kill("Sam", null, "void", true), T0 + 13_000);
        // seeing the player again brings them back to ALIVE after a non-final death only
        Assessment s = PlayerSkill.assess(m.player("Sam"), T0 + 14_000);
        assertTrue(hasHabit(s, "Bed hunter"), s.habits().toString());
        assertTrue(hasHabit(s, "Base defender"), s.habits().toString());
        assertTrue(hasHabit(s, "Falls to void"), s.habits().toString());
    }

    @Test
    void gearAndSurvivalReflectObservedSet() {
        IntelModel m = match("Blue");
        m.listed("Sam", "Blue", T0);
        Gear g = GearReader.read(seen("minecraft:diamond_sword", "minecraft:fire_charge",
                "minecraft:diamond_leggings", "minecraft:diamond_boots"), null);
        m.seePlayer("Sam", "Blue", g, new Vec3(0, 70, 0), 20f, T0);
        m.apply(new Event.Kill("Enemy", "Sam", "killed", false), T0 + 5000);
        Assessment s = PlayerSkill.assess(m.player("Sam"), T0 + 120_000);
        assertTrue(s.gear().score() >= 75, "gear " + s.gear().score());
        assertTrue(s.survival().score() >= 60, "survival " + s.survival().score());
        assertTrue(s.survival().known());
        assertTrue(hasHabit(s, "Well geared"), s.habits().toString());
        assertTrue(s.evidence().stream().anyMatch(e -> e.contains("Gear")), s.evidence().toString());
    }

    @Test
    void roamSpanAndMediumMovementSamples() {
        IntelModel m = match("Blue");
        m.listed("Sam", "Blue", T0);
        m.seePlayer("Sam", "Blue", (Gear) null, new Vec3(0, 70, 0), 20f, T0 + 1000);
        m.seePlayer("Sam", "Blue", (Gear) null, new Vec3(10, 70, 0), 20f, T0 + 2000);
        m.observeMovement("Sam", new Vec3(0, 70, 0), T0 + 1000, new Vec3(10, 70, 0), T0 + 2000,
                false, true);
        assertEquals(10, m.player("Sam").roamSpan(), 0.001);
        assertEquals(0, m.player("Sam").bridgeSamples, "sprinting is not bridging");
        assertTrue(m.player("Sam").sprintDistance > 9);
    }

    @Test
    void expandedHabitsKeepEveryKnownHabit() {
        IntelModel m = match("Blue");
        m.listed("Sam", "Blue", T0);
        m.seeBed("Blue", new BlockPos(5, 70, 5), new BedDefence.Layers(
                java.util.List.of(Map.of("minecraft:white_wool", 8)), java.util.List.of(0)), T0);
        Seen full = new Seen("", "", "minecraft:diamond_leggings", "minecraft:diamond_boots",
                "minecraft:diamond_sword", "minecraft:fire_charge", Map.of("minecraft:sharpness", 1),
                Map.of("minecraft:protection", 1), true);
        Gear diamond = GearReader.read(full, null);
        for (int i = 0; i < 6; i++) {
            m.seePlayer("Sam", "Blue", full, diamond, new Vec3(6 + i * 0.2, 70, 6), 20f,
                    T0 + 1000 + i * 500L);
        }
        walk(m, "Sam", T0 + 5000, 5.2, 8, true, false);
        for (int i = 0; i < 8; i++) m.apply(new Event.Pickup("Sam", "1 Emerald"), T0 + 10_000 + i * 100L);
        for (int i = 0; i < 4; i++) m.apply(new Event.Upgrade("Sam", "Wool"), T0 + 11_000 + i * 100L);
        m.apply(new Event.BedBroken("Red", "Sam"), T0 + 12_000);
        m.apply(new Event.BedBroken("Yellow", "Sam"), T0 + 13_000);
        m.apply(new Event.Kill("Enemy1", "Sam", "fireball", false), T0 + 14_000);
        m.apply(new Event.Kill("Enemy2", "Sam", "knock", false), T0 + 15_000);
        m.apply(new Event.Kill("Enemy3", "Sam", "shot", false), T0 + 16_000);
        m.apply(new Event.Kill("Sam", null, "void", false), T0 + 17_000);
        m.apply(new Event.Kill("Sam", null, "void", false), T0 + 18_000);
        // the deaths took what they carried: back in the same gear
        m.seePlayer("Sam", "Blue", full, diamond, new Vec3(6, 70, 6), 20f, T0 + 19_000);
        Assessment s = PlayerSkill.assess(m.player("Sam"), T0 + 20_000);
        assertTrue(s.habits().size() >= 8, s.habits().toString());
        assertTrue(hasHabit(s, "Falls to void"), s.habits().toString());
        assertTrue(hasHabit(s, "Invisible"), s.habits().toString());
        assertTrue(hasHabit(s, "Well geared"), s.habits().toString());
    }

    private static boolean hasHabit(Assessment s, String habit) {
        Predicate<String> match = h -> h.equals(habit);
        return s.habits().stream().anyMatch(match);
    }
}
