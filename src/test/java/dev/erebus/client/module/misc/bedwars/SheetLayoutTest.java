package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Event;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.TeamLine;
import dev.erebus.client.module.misc.bedwars.GearReader.Gear;
import dev.erebus.client.module.misc.bedwars.GearReader.Seen;
import dev.erebus.client.module.misc.bedwars.SheetLayout.Kind;
import dev.erebus.client.module.misc.bedwars.SheetLayout.Line;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class SheetLayoutTest {
    private static final long T0 = 1_000_000;

    private static TeamLine line(String text) {
        TeamLine l = BedwarsTexts.teamLine(text);
        assertNotNull(l, text);
        return l;
    }

    private static Gear iron() {
        return GearReader.read(new Seen("", "", "minecraft:iron_leggings", "minecraft:iron_boots",
                "minecraft:iron_sword", "minecraft:fire_charge", Map.of(), Map.of(), false), null);
    }

    private static List<Line> build(IntelModel m, long now) {
        List<ThreatRules.Score> scores = new ArrayList<>();
        TeamIntel yours = m.yourTeam();
        Vec3 bed = yours != null && yours.bedPos != null ? Vec3.atCenterOf(yours.bedPos.value()) : null;
        for (TeamIntel t : m.teams()) scores.add(ThreatRules.score(t, yours, bed, now));
        List<ThreatRules.Suggestion> sug = ThreatRules.suggest(scores, yours, m, now);
        return SheetLayout.build(m, scores, sug, now);
    }

    private static List<String> texts(List<Line> lines) {
        return lines.stream().map(Line::text).toList();
    }

    @Test
    void summaryComesFirst() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        m.seePlayer("Sam", "Red", iron(), new Vec3(2, 70, 2), 20f, T0);
        List<Line> lines = build(m, T0);
        assertEquals(Kind.TITLE, lines.get(0).kind());
        assertEquals("Bedwars Intel", lines.get(0).text());
        int summary = -1, biggest = -1, firstHeading = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).text().equals("Summary")) summary = i;
            if (lines.get(i).text().startsWith("Biggest threat:")) biggest = i;
            if (lines.get(i).kind() == Kind.HEADING && !lines.get(i).text().equals("Summary") && firstHeading < 0) {
                firstHeading = i;
            }
        }
        assertTrue(summary >= 0 && summary < biggest, "summary then biggest threat");
        assertTrue(biggest < firstHeading, "the summary comes before the team sections");
        assertTrue(texts(lines).stream().anyMatch(t -> t.contains(" — ")), "a suggestion line with its reason");
    }

    @Test
    void yourTeamThenOthers() {
        IntelModel m = new IntelModel();
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        m.apply(line("&9B&f Blue: &a&l✓"), T0);
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        List<Line> lines = build(m, T0);
        List<String> headings = lines.stream().filter(l -> l.kind() == Kind.HEADING).map(Line::text).toList();
        assertEquals(List.of("Summary", "Green (you)", "Red", "Blue"), headings);
    }

    @Test
    void brokenBedShowsWhoAndAge() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.apply(line("&cR&f Red: &a&l✓"), T0);
        m.apply(new Event.BedBroken("Red", "Steve"), T0);
        List<Line> lines = build(m, T0 + 120_000);
        assertTrue(texts(lines).contains("Bed: broken by Steve 2 min ago"), texts(lines).toString());
        // a team whose bed is alive says so
        assertTrue(texts(lines).contains("Bed: alive"));
    }

    @Test
    void unknownShowsQuestionMark() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.seePlayer("Sam", "Red", null, null, 20f, T0);
        List<Line> lines = build(m, T0);
        assertTrue(texts(lines).contains("Bed: unknown"), texts(lines).toString());
        assertTrue(texts(lines).stream().anyMatch(t -> t.contains("gear ?")), texts(lines).toString());
        // a defence that was never measured is unknown too
        assertTrue(texts(lines).stream().anyMatch(t -> t.equals("Defence: ?")));
    }

    @Test
    void playerLineHasAge() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.seePlayer("Sam", "Green", iron(), new Vec3(1, 70, 1), 17.5f, T0);
        List<Line> lines = build(m, T0 + 12_000);
        String player = texts(lines).stream().filter(t -> t.startsWith("Sam: ")).findFirst().orElse(null);
        assertNotNull(player);
        assertTrue(player.contains("ALIVE"), player);
        assertTrue(player.contains("iron armour"), player);
        assertTrue(player.contains("iron sword"), player);
        assertTrue(player.contains("fire charge"), player);
        assertTrue(player.contains("17.5 hp"), player);
        assertTrue(player.contains("seen 12 s ago"), player);
    }

    @Test
    void defenceDiagramAndBar() {
        IntelModel m = new IntelModel();
        m.apply(line("&aG&f Green: &a&l✓&7 YOU"), T0);
        m.seeBed("Green", new BlockPos(0, 70, 0), new BedDefence.Layers(
                List.of(Map.of("minecraft:white_wool", 3, "minecraft:end_stone", 1)), List.of(2)), T0);
        List<Line> lines = build(m, T0);
        List<String> diagrams = lines.stream().filter(l -> l.kind() == Kind.DIAGRAM).map(Line::text).toList();
        assertEquals(1, diagrams.size());
        assertTrue(diagrams.get(0).startsWith("L1 "), diagrams.get(0));
        assertTrue(diagrams.get(0).contains("W") && diagrams.get(0).contains("E") && diagrams.get(0).contains("."),
                diagrams.get(0));
        assertTrue(lines.stream().anyMatch(l -> l.kind() == Kind.BAR && l.text().matches("\\d\\.\\d\\d")));
    }
}
