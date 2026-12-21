package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Event;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.TeamLine;
import dev.erebus.client.module.misc.bedwars.GearReader.Gear;
import dev.erebus.client.module.misc.bedwars.GearReader.Seen;
import dev.erebus.client.module.misc.bedwars.TeamAnalysis.AttackAdvice;
import dev.erebus.client.module.misc.bedwars.TeamAnalysis.TeamAssessment;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** Team reviews, attack advice and 1, 2 and 3 player teams. */
class TeamAnalysisTest {
    private static final long T0 = 1_000_000;
    private static final long NOW = T0 + 60_000;
    private static final Vec3 BED = new Vec3(0.5, 70, 0.5);

    private static TeamLine line(String text) {
        TeamLine l = BedwarsTexts.teamLine(text);
        assertNotNull(l, text);
        return l;
    }

    private static Gear gear(String legs, String boots, String sword, int sharp, int prot, String off) {
        Map<String, Integer> me = sharp > 0 ? Map.of("minecraft:sharpness", sharp) : Map.of();
        Map<String, Integer> ae = prot > 0 ? Map.of("minecraft:protection", prot) : Map.of();
        return GearReader.read(new Seen("", "", legs, boots, sword, off, me, ae, false), null);
    }

    private static Gear diamond() {
        return gear("minecraft:diamond_leggings", "minecraft:diamond_boots", "minecraft:diamond_sword", 1, 2,
                "minecraft:fire_charge");
    }

    private static Gear leather() {
        return gear("minecraft:leather_leggings", "minecraft:leather_boots", "minecraft:wooden_sword", 0, 0, "");
    }

    private static IntelModel squadsMine() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.seeBed("Green", new BlockPos(0, 70, 0), new BedDefence.Layers(List.of(), List.of()), T0);
        for (String name : new String[]{"You", "Mate1", "Mate2", "Mate3"}) {
            m.listed(name, "Green", T0);
            m.seePlayer(name, "Green", diamond(), new Vec3(1, 70, 1), 20f, T0);
        }
        return m;
    }

    @Test
    void teamReviewCombinesMembersGearResourcesAndHabits() {
        IntelModel m = squadsMine();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        m.listed("Alex", "Blue", T0);
        m.seeBed("Blue", new BlockPos(30, 70, 30), new BedDefence.Layers(
                List.of(Map.of("minecraft:white_wool", 8)), List.of(0)), T0);
        m.seePlayer("Sam", "Blue", leather(), new Vec3(30, 70, 30), 20f, T0 + 1000);
        m.seePlayer("Alex", "Blue", leather(), new Vec3(31, 70, 30), 20f, T0 + 1000);
        m.apply(new Event.Pickup("Sam", "2 Emeralds"), T0 + 2000);
        m.apply(new Event.Upgrade("Sam", "Wool"), T0 + 3000);
        m.apply(new Event.Upgrade("Sam", "Sharpened Swords"), T0 + 4000);
        m.apply(new Event.Kill("Enemy", "Sam", "fireball", false), T0 + 5000);
        TeamAssessment a = TeamAnalysis.assess(m.team("Blue"), m, NOW);
        assertEquals("Blue", a.team());
        assertEquals(4, a.capacity(), "squads roster sets capacity 4");
        assertEquals(2, a.alive());
        assertEquals(2, a.members().size());
        assertEquals(0, a.avgArmour());
        assertEquals(1, a.upgrades());
        assertTrue(a.weakDefence());
        assertEquals(2, a.resources().get("Emerald"));
        assertTrue(a.purchases().containsKey("Sharpened Swords"));
        assertTrue(a.habits().stream().anyMatch(h -> h.contains("Thin bed defence")), a.habits().toString());
        assertTrue(a.weaknesses().stream().anyMatch(w -> w.contains("alive")), a.weaknesses().toString());
    }

    @Test
    void goodAttackWhenYourTeamIsStrongerAndEnemyBedIsThin() {
        IntelModel m = squadsMine();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        m.listed("Alex", "Blue", T0);
        m.seeBed("Blue", new BlockPos(30, 70, 30), new BedDefence.Layers(
                List.of(Map.of("minecraft:white_wool", 8)), List.of(0)), T0);
        m.seePlayer("Sam", "Blue", leather(), new Vec3(30, 70, 30), 20f, NOW - 1000);
        m.seePlayer("Alex", "Blue", leather(), new Vec3(31, 70, 30), 20f, NOW - 1000);
        AttackAdvice advice = TeamAnalysis.advise(m.team("Blue"), m.yourTeam(), m, NOW);
        assertEquals("Good attack", advice.verdict(), advice.summary() + " " + advice.reasons());
        assertTrue(advice.score() >= 68, "score " + advice.score());
        assertTrue(advice.confidence() >= 0.35, "confidence " + advice.confidence());
        assertTrue(advice.reasons().stream().anyMatch(r -> r.startsWith("Skill")), advice.reasons().toString());
        assertTrue(advice.reasons().stream().anyMatch(r -> r.contains("GEAR") || r.contains("Gear")),
                advice.reasons().toString());
    }

    @Test
    void avoidWhenYourTeamIsWeakAndEnemyIsStrong() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        for (String name : new String[]{"You"}) {
            m.listed(name, "Green", T0);
            m.seePlayer(name, "Green", leather(), new Vec3(0, 70, 0), 20f, NOW - 1000);
        }
        m.listed("You2", "Green", T0);
        m.listed("You3", "Green", T0);
        m.listed("You4", "Green", T0);
        for (String name : new String[]{"Enemy1", "Enemy2", "Enemy3", "Enemy4"}) {
            m.listed(name, "Red", T0);
            m.seePlayer(name, "Red", diamond(), new Vec3(40, 70, 40), 20f, NOW - 1000);
        }
        m.apply(new Event.Kill("You", "Enemy1", "killed", false), T0 + 10_000);
        m.apply(new Event.Kill("You", "Enemy2", "killed", false), T0 + 11_000);
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        m.seeBed("Red", new BlockPos(40, 70, 40), new BedDefence.Layers(
                List.of(Map.of("minecraft:white_wool", 8)), List.of(0)), T0);
        m.apply(new Event.BedBroken("Green", "Enemy1"), T0 + 12_000);
        m.seeBed("Red", new BlockPos(40, 70, 40), new BedDefence.Layers(
                List.of(Map.of("minecraft:obsidian", 12)), List.of(0)), NOW - 2000);
        AttackAdvice advice = TeamAnalysis.advise(m.team("Red"), m.yourTeam(), m, NOW);
        assertTrue(advice.verdict().equals("Avoid") || advice.verdict().equals("Risky"),
                advice.verdict() + " " + advice.score() + " " + advice.reasons());
        assertTrue(advice.score() < 52, "score " + advice.score() + " " + advice.reasons());
        assertTrue(advice.reasons().stream().anyMatch(r -> r.contains("bed")), advice.reasons().toString());
    }

    @Test
    void earlyRosterGivesEvenFightBeforeWorldSightings() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("You", "Green", T0);
        m.seePlayer("You", "Green", leather(), new Vec3(0, 70, 0), 20f, NOW);
        for (String n : new String[]{"Mate1", "Mate2", "Mate3"}) m.listed(n, "Green", T0);
        for (String n : new String[]{"B1", "B2", "B3", "B4"}) m.listed(n, "Blue", T0);
        AttackAdvice advice = TeamAnalysis.advise(m.team("Blue"), m.yourTeam(), m, NOW);
        assertEquals("Even fight", advice.verdict(), advice.summary() + " " + advice.reasons());
        assertTrue(advice.confidence() >= 0.35, "confidence " + advice.confidence());
        ThreatRules.Score score = ThreatRules.score(m.team("Blue"), m.yourTeam(), BED, NOW, m.teamSize());
        assertTrue(score.threat() >= 0.2, "early threat " + score.threat());
        assertTrue(score.confidence() >= 0.3, "early confidence " + score.confidence());
        TeamAssessment a = TeamAnalysis.assess(m.team("Blue"), m, NOW);
        assertEquals(4, a.members().size(), "tab-list players are already on the roster");
    }

    @Test
    void exactSidebarCountOnBedlessTeamSetsAliveAndKnownLife() {
        IntelModel m = squadsMine();
        m.apply(line("&9B&f Blue: &a1"), NOW);
        for (String n : new String[]{"B1", "B2", "B3", "B4"}) m.listed(n, "Blue", NOW);
        TeamAssessment a = TeamAnalysis.assess(m.team("Blue"), m, NOW);
        assertEquals(1, a.alive());
        assertEquals(4, a.knownLife());
        assertEquals(4, a.capacity());
    }

    @Test
    void attackAdviceNeedsEnoughIntel() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        m.listed("Sam", "Red", T0);
        AttackAdvice advice = TeamAnalysis.advise(m.team("Red"), m.yourTeam(), m, NOW);
        assertEquals("Scout first", advice.verdict(), advice.summary() + " " + advice.reasons());
        assertTrue(advice.confidence() < 0.35, "confidence " + advice.confidence());
    }

    @Test
    void eliminatedTeamHasNothingToAttack() {
        IntelModel m = squadsMine();
        m.apply(line("&9B&f Blue: &a0"), T0);
        m.listed("Sam", "Blue", T0);
        m.apply(new Event.TeamOut("Blue"), T0 + 1000);
        AttackAdvice advice = TeamAnalysis.advise(m.team("Blue"), m.yourTeam(), m, NOW);
        assertEquals("Eliminated", advice.verdict());
        assertFalse(advice.reasons().isEmpty());
    }

    @Test
    void unknownOwnTeamOrEmptyTargetStaysScoutFirst() {
        IntelModel m = new IntelModel();
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("Sam", "Blue", T0);
        m.seeBed("Blue", new BlockPos(30, 70, 30), new BedDefence.Layers(List.of(), List.of()), T0);
        m.seePlayer("Sam", "Blue", leather(), new Vec3(30, 70, 30), 20f, NOW - 1000);
        AttackAdvice noMine = TeamAnalysis.advise(m.team("Blue"), m.yourTeam(), m, NOW);
        assertEquals("Scout first", noMine.verdict(), String.valueOf(noMine.reasons()));
        assertTrue(noMine.confidence() < 0.25, "confidence " + noMine.confidence());

        IntelModel empty = new IntelModel();
        empty.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        empty.apply(line("&9B&f Blue: &a&l✓"), T0);
        empty.listed("You", "Green", T0);
        empty.seePlayer("You", "Green", diamond(), new Vec3(1, 70, 1), 20f, NOW - 1000);
        empty.seeBed("Blue", new BlockPos(30, 70, 30), new BedDefence.Layers(
                List.of(Map.of("minecraft:white_wool", 8)), List.of(0)), T0);
        AttackAdvice noMembers = TeamAnalysis.advise(empty.team("Blue"), empty.yourTeam(), empty, NOW);
        assertEquals("Scout first", noMembers.verdict(), String.valueOf(noMembers.reasons()));
        assertTrue(noMembers.confidence() < 0.25, "confidence " + noMembers.confidence());
    }

    @Test
    void unknownBedIsNotTreatedAsNoBed() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("You", "Green", T0);
        m.seePlayer("You", "Green", diamond(), new Vec3(1, 70, 1), 20f, NOW - 1000);
        m.listed("Sam", "Blue", T0);
        m.seePlayer("Sam", "Blue", leather(), new Vec3(30, 70, 30), 20f, NOW - 1000);
        AttackAdvice advice = TeamAnalysis.advise(m.team("Blue"), m.yourTeam(), m, NOW);
        assertFalse(advice.reasons().stream().anyMatch(r -> r.contains("has no bed")),
                String.valueOf(advice.reasons()));
        assertFalse(advice.reasons().stream().anyMatch(r -> r.contains("Your bed is gone")),
                String.valueOf(advice.reasons()));
        assertTrue(advice.reasons().stream().anyMatch(r -> r.contains("not measured")),
                String.valueOf(advice.reasons()));
    }

    @Test
    void knownNoBedStillCountsForBothSides() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.listed("You", "Green", T0);
        m.seePlayer("You", "Green", diamond(), new Vec3(1, 70, 1), 20f, NOW - 1000);
        m.listed("Sam", "Blue", T0);
        m.seePlayer("Sam", "Blue", leather(), new Vec3(30, 70, 30), 20f, NOW - 1000);
        m.apply(new Event.BedBroken("Blue", "You"), T0 + 1000);
        m.apply(new Event.BedBroken("Green", "Sam"), T0 + 2000);
        AttackAdvice advice = TeamAnalysis.advise(m.team("Blue"), m.yourTeam(), m, NOW);
        assertTrue(advice.reasons().stream().anyMatch(r -> r.contains("has no bed")),
                String.valueOf(advice.reasons()));
        assertTrue(advice.reasons().stream().anyMatch(r -> r.contains("Your bed is gone")),
                String.valueOf(advice.reasons()));
    }

    @Test
    void teamSizeReadsOneTwoThreeAndFourPlayerRosters() {
        IntelModel solo = new IntelModel();
        solo.apply(line("&cR&f Red: &a&l✓"), T0);
        solo.listed("A", "Red", T0);
        assertEquals(1, solo.teamSize());
        assertEquals(1, solo.knownTeamSize());

        IntelModel doubles = new IntelModel();
        doubles.apply(line("&cR&f Red: &a&l✓"), T0);
        doubles.apply(line("&9B&f Blue: &a&l✓"), T0);
        for (String n : new String[]{"A", "B"}) doubles.listed(n, "Red", T0);
        for (String n : new String[]{"C"}) doubles.listed(n, "Blue", T0);
        assertEquals(2, doubles.teamSize(), "the largest roster seen gives the arena team size");

        IntelModel triples = new IntelModel();
        triples.apply(line("&cR&f Red: &a&l✓"), T0);
        for (String n : new String[]{"A", "B", "C"}) triples.listed(n, "Red", T0);
        assertEquals(3, triples.teamSize());

        IntelModel empty = new IntelModel();
        empty.apply(line("&cR&f Red: &a&l✓"), T0);
        assertEquals(0, empty.knownTeamSize());
        assertEquals(1, empty.teamSize());
    }

    @Test
    void threatAndSuggestionsUseSoloDoublesAndTriplesSizes() {
        // solo: one alive player is the whole team
        IntelModel solo = new IntelModel();
        solo.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        solo.apply(line("&cR&f Red: &a&l✓"), T0);
        solo.listed("R1", "Red", T0);
        solo.seePlayer("R1", "Red", (Gear) null, new Vec3(100, 70, 100), 20f, T0);
        assertEquals(1, solo.teamSize());
        ThreatRules.Score s1 = ThreatRules.score(solo.team("Red"), solo.yourTeam(), BED, NOW, solo.teamSize());
        assertEquals(0.30, s1.threat(), 1e-9, "solo 1 of 1 alive");

        // doubles: one known alive of a two-player roster
        IntelModel doubles = new IntelModel();
        doubles.apply(line("&9B&f Blue: &a1"), T0);
        doubles.listed("B1", "Blue", T0);
        doubles.listed("B2", "Blue", T0);
        doubles.seePlayer("B1", "Blue", (Gear) null, new Vec3(100, 70, 100), 20f, T0);
        assertEquals(2, doubles.teamSize());
        List<ThreatRules.Suggestion> d = ThreatRules.suggest(
                List.of(ThreatRules.score(doubles.team("Blue"), null, BED, NOW, doubles.teamSize())),
                null, doubles, NOW);
        assertTrue(d.stream().anyMatch(x -> x.action().equals("Hunt Blue")
                && x.reason().equals("no bed, 1 of 2 alive")), d.toString());

        // triples: two alive of a three-player roster
        IntelModel triples = new IntelModel();
        triples.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        triples.apply(line("&9B&f Blue: &a&l✓"), T0);
        for (String n : new String[]{"B1", "B2", "B3"}) triples.listed(n, "Blue", T0);
        triples.seePlayer("B1", "Blue", (Gear) null, new Vec3(100, 70, 100), 20f, T0);
        triples.seePlayer("B2", "Blue", (Gear) null, new Vec3(102, 70, 100), 20f, T0);
        assertEquals(3, triples.teamSize());
        ThreatRules.Score s3 = ThreatRules.score(triples.team("Blue"), triples.yourTeam(), BED, NOW,
                triples.teamSize());
        assertEquals(0.30 * (2 + 0.7) / 3, s3.threat(), 1e-9, "triples: two seen alive plus one listed");
    }
}
