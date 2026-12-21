package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Event;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.NextEvent;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.TeamLine;
import dev.erebus.client.module.misc.bedwars.GearReader.Gear;
import dev.erebus.client.module.misc.bedwars.GearReader.Seen;
import dev.erebus.client.module.misc.bedwars.ThreatRules.Score;
import dev.erebus.client.module.misc.bedwars.ThreatRules.Suggestion;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ThreatRulesTest {
    private static final long NOW = 1_000_000;
    private static final Vec3 YOUR_BED = new Vec3(0.5, 70, 0.5);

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

    private static List<Score> scores(IntelModel m, long now) {
        TeamIntel yours = m.yourTeam();
        Vec3 bed = yours != null && yours.bedPos != null ? Vec3.atCenterOf(yours.bedPos.value()) : null;
        List<Score> out = new ArrayList<>();
        for (TeamIntel t : m.teams()) out.add(ThreatRules.score(t, yours, bed, now, m.teamSize()));
        return out;
    }

    /** Yours (Green) with a known bed. */
    private static IntelModel mine() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), NOW);
        m.seeBed("Green", new BlockPos(0, 70, 0), new BedDefence.Layers(List.of(), List.of()), NOW);
        return m;
    }

    private static void fullDiamondTeam(IntelModel m, String team, long now) {
        m.apply(line("&cR&f Red: &a&l✓"), now);
        String[] names = {"Sam", "Alex", "Steve", "Sam2"};
        for (int i = 0; i < names.length; i++) {
            m.seePlayer(names[i], team, diamond(), new Vec3(2 + i, 70, 1), 20f, now);
        }
    }

    @Test
    void fullTeamDiamondThreatHigh() {
        IntelModel m = mine();
        fullDiamondTeam(m, "Red", NOW);
        m.seeBed("Red", new BlockPos(40, 70, 40), new BedDefence.Layers(List.of(), List.of()), NOW);
        TeamIntel red = m.team("Red");
        Score s = ThreatRules.score(red, m.yourTeam(), YOUR_BED, NOW);
        // 4 of 4 alive (0.30) + diamond armour (0.20) + diamond swords (0.15) + both upgrades (0.10) + fire charge
        // (0.10)
        // + players at your bed (0.15) = 1.00
        assertTrue(s.threat() >= 0.85, "threat " + s.threat());
        assertTrue(s.threat() <= 1.0);
        assertEquals(1.0, s.confidence(), 1e-9);
        assertTrue(red.upgrades.containsKey("Sharpened Swords"));
        assertTrue(red.upgrades.keySet().stream().anyMatch(u -> u.startsWith("Reinforced Armor")));
    }

    @Test
    void woolBedHalfTeamIsOpportunity() {
        IntelModel m = mine();
        m.apply(line("&9B&f Blue: &a&l✓"), NOW);
        m.seeBed("Blue", new BlockPos(30, 70, 30), new BedDefence.Layers(
                List.of(Map.of("minecraft:white_wool", 8)), List.of(0)), NOW);
        m.listed("Sam2", "Blue", NOW);
        m.listed("Alex2", "Blue", NOW);
        m.seePlayer("Sam", "Blue", leather(), new Vec3(30, 70, 30), 20f, NOW);
        m.seePlayer("Alex", "Blue", leather(), new Vec3(31, 70, 30), 20f, NOW);
        Score s = ThreatRules.score(m.team("Blue"), m.yourTeam(), YOUR_BED, NOW, m.teamSize());
        // wool-only bed (0.40) + at most half alive (0.30) + leather armour (0.20) + no Protection (0.10) = 1.00
        assertTrue(s.opportunity() >= 0.9, "opportunity " + s.opportunity());
        assertTrue(s.opportunity() <= 1.0);
    }

    @Test
    void unknownLowersConfidenceNotThreat() {
        IntelModel m = mine();
        m.apply(line("&cR&f Red: &a&l✓"), NOW);
        for (String n : new String[]{"Sam2", "Sam3", "Sam4"}) m.listed(n, "Red", NOW);
        m.seePlayer("Sam", "Red", null, null, 20f, NOW);
        Score bare = ThreatRules.score(m.team("Red"), m.yourTeam(), YOUR_BED, NOW, m.teamSize());
        // one confirmed alive plus three tab-listed players at 0.7 weight each; unknown gear adds nothing
        assertEquals(0.30 * (1 + 3 * 0.7) / 4, bare.threat(), 1e-9);
        double bareConfidence = bare.confidence();
        assertTrue(bareConfidence >= 0.3, "tab-list presence gives a usable early read: " + bareConfidence);
        assertTrue(bareConfidence < 0.6, "confidence " + bareConfidence);
        // seeing the same player's gear and position raises the threat and the confidence
        m.seePlayer("Sam", "Red", diamond(), new Vec3(20, 70, 20), 20f, NOW);
        Score seen = ThreatRules.score(m.team("Red"), m.yourTeam(), YOUR_BED, NOW);
        assertTrue(seen.threat() > bare.threat());
        assertTrue(seen.confidence() > bareConfidence);
    }

    @Test
    void defendWhenThreatNearBed() {
        IntelModel m = mine();
        fullDiamondTeam(m, "Red", NOW);
        List<Suggestion> s = ThreatRules.suggest(scores(m, NOW), m.yourTeam(), m, NOW);
        assertEquals("Defend", s.get(0).action());
        assertTrue(s.get(0).reason().contains("Red"), s.get(0).reason());
        assertTrue(s.get(0).reason().contains("fire charge"), s.get(0).reason());
        assertTrue(s.get(0).reason().contains("players near your bed"), s.get(0).reason());
    }

    @Test
    void rushWeakBed() {
        IntelModel m = mine();
        m.apply(line("&9B&f Blue: &a&l✓"), NOW);
        m.seeBed("Blue", new BlockPos(30, 70, 30), new BedDefence.Layers(
                List.of(Map.of("minecraft:white_wool", 8)), List.of(0)), NOW);
        m.listed("Sam2", "Blue", NOW);
        m.listed("Alex2", "Blue", NOW);
        m.seePlayer("Sam", "Blue", leather(), new Vec3(30, 70, 30), 20f, NOW);
        m.seePlayer("Alex", "Blue", leather(), new Vec3(31, 70, 30), 20f, NOW);
        List<Suggestion> s = ThreatRules.suggest(scores(m, NOW), m.yourTeam(), m, NOW);
        assertEquals("Rush Blue", s.get(0).action());
        assertTrue(s.get(0).reason().contains("wool-only bed"), s.get(0).reason());
        assertTrue(s.get(0).reason().contains("3 of 4 alive"), s.get(0).reason());
    }

    @Test
    void huntBedlessTeam() {
        IntelModel m = mine();
        m.apply(line("&cR&f Red: &a1"), NOW);
        m.seePlayer("Sam", "Red", leather(), new Vec3(60, 70, 60), 20f, NOW);
        List<Suggestion> s = ThreatRules.suggest(scores(m, NOW), m.yourTeam(), m, NOW);
        assertEquals("Hunt Red", s.get(0).action());
        assertEquals("no bed, 1 of 1 alive", s.get(0).reason(), "a one-player roster is a solo team");
    }

    @Test
    void exactSidebarCountOnBedlessTeamIsUsedForThreatAndHunt() {
        IntelModel m = mine();
        m.apply(line("&9B&f Blue: &a1"), NOW + 500);
        for (String n : new String[]{"Sam", "Alex", "Steve", "Sam2"}) m.listed(n, "Blue", NOW + 500);
        Score s = ThreatRules.score(m.team("Blue"), m.yourTeam(), YOUR_BED, NOW + 1000, m.teamSize());
        assertEquals(0.30 * 1 / 4, s.threat(), 1e-9, "sidebar says 1 of 4 alive, not 4 listed");
        List<Suggestion> su = ThreatRules.suggest(scores(m, NOW + 1000), m.yourTeam(), m, NOW + 1000);
        assertTrue(su.stream().anyMatch(x -> x.action().equals("Hunt Blue") && x.reason().contains("1 of 4 alive")),
                su.toString());
    }

    @Test
    void huntCountsListedTeammateWhenAnotherIsKnownDead() {
        IntelModel m = mine();
        m.apply(line("&cR&f Red: &a&l✓"), NOW);
        m.listed("Sam", "Red", NOW);
        m.listed("Alex", "Red", NOW);
        m.apply(new Event.BedBroken("Red", "You"), NOW + 100);
        m.apply(new Event.Kill("Sam", "You", "killed", false), NOW + 200);
        List<Suggestion> su = ThreatRules.suggest(scores(m, NOW + 1000), m.yourTeam(), m, NOW + 1000);
        assertTrue(su.stream().anyMatch(x -> x.action().equals("Hunt Red") && x.reason().contains("1 of 2 alive")),
                su.toString());
    }

    @Test
    void scoutWhenBlind() {
        IntelModel m = new IntelModel();
        List<Score> sc = scores(m, NOW);
        assertTrue(sc.isEmpty());
        List<Suggestion> s = ThreatRules.suggest(sc, null, m, NOW);
        assertEquals(1, s.size());
        assertEquals("Scout", s.get(0).action());
        assertEquals("too little seen to judge", s.get(0).reason());
    }

    @Test
    void atMostThreeSuggestionsSorted() {
        IntelModel m = mine();
        fullDiamondTeam(m, "Red", NOW); // Defend
        m.apply(line("&9B&f Blue: &a&l✓"), NOW);
        m.seeBed("Blue", new BlockPos(30, 70, 30), new BedDefence.Layers(
                List.of(Map.of("minecraft:white_wool", 8)), List.of(0)), NOW);
        m.seePlayer("Sam", "Blue", leather(), new Vec3(30, 70, 30), 20f, NOW);
        m.seePlayer("Alex", "Blue", leather(), new Vec3(31, 70, 30), 20f, NOW); // Rush
        m.apply(line("&eY&f Yellow: &a1"), NOW);
        m.seePlayer("Sam2", "Yellow", leather(), new Vec3(50, 70, 50), 20f, NOW); // Hunt
        m.setNextEvent(new NextEvent("Diamond II", 30), NOW); // Upgrade
        List<Suggestion> s = ThreatRules.suggest(scores(m, NOW), m.yourTeam(), m, NOW);
        assertEquals(3, s.size());
        for (int i = 1; i < s.size(); i++) {
            assertTrue(s.get(i - 1).weight() >= s.get(i).weight(), "sorted by weight");
        }
        Set<String> actions = Set.of("Defend", "Rush Blue", "Hunt Yellow", "Upgrade");
        for (Suggestion x : s) {
            assertTrue(actions.contains(x.action()), x.action());
        }
        assertTrue(s.stream().anyMatch(x -> x.action().equals("Upgrade") && x.reason().contains("Diamond II")));
    }

    @Test
    void upgradeNeedsCloseDiamondAndMissingTeamUpgrade() {
        IntelModel m = mine();
        m.setNextEvent(new NextEvent("Diamond II", 45), NOW);
        List<Suggestion> s = ThreatRules.suggest(scores(m, NOW), m.yourTeam(), m, NOW);
        assertTrue(s.stream().anyMatch(x -> x.action().equals("Upgrade") && x.reason().contains("Diamond II in 45 s")));
        m.setNextEvent(new NextEvent("Diamond II", 120), NOW);
        assertTrue(ThreatRules.suggest(scores(m, NOW), m.yourTeam(), m, NOW).stream()
                .noneMatch(x -> x.action().equals("Upgrade")));
    }

    @Test
    void rosterAloneGivesThreatAndAUsefulScoutFromTheFirstSeconds() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), NOW);
        m.apply(line("&9B&f Blue: &a&l✓"), NOW);
        m.listed("You", "Green", NOW);
        m.seePlayer("You", "Green", leather(), new Vec3(0, 70, 0), 20f, NOW);
        for (int i = 0; i < 4; i++) m.listed("B" + i, "Blue", NOW);
        Score s = ThreatRules.score(m.team("Blue"), m.yourTeam(), YOUR_BED, NOW, m.teamSize());
        assertTrue(s.threat() >= 0.20, "listed roster gives early threat: " + s.threat());
        assertTrue(s.confidence() >= 0.3, "listed roster gives early confidence: " + s.confidence());
        List<Suggestion> su = ThreatRules.suggest(scores(m, NOW), m.yourTeam(), m, NOW);
        assertTrue(su.stream().anyMatch(x -> x.action().equals("Scout Blue")), su.toString());
        assertTrue(su.stream().anyMatch(x -> x.action().equals("Scout Blue")
                && x.reason().contains("listed")), su.toString());
    }

    @Test
    void bedGoneAndNoOneAliveIsNoOpportunity() {
        IntelModel m = mine();
        m.apply(line("&9B&f Blue: &a0"), NOW);
        m.apply(new Event.TeamOut("Blue"), NOW);
        Score s = ThreatRules.score(m.team("Blue"), m.yourTeam(), YOUR_BED, NOW, m.teamSize());
        assertEquals(0.0, s.opportunity(), 1e-9);
        assertEquals(0.0, s.threat(), 1e-9);
    }
}
