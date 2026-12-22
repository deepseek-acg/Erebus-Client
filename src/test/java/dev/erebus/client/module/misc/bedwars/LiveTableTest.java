package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class LiveTableTest {
    private static final long NOW = 1_000_000;
    private static final Vec3 YOU = new Vec3(0, 64, 0);

    private static IntelModel match() {
        IntelModel m = new IntelModel();
        m.apply(new BedwarsTexts.TeamLine("R", "Red", BedwarsTexts.Status.BED, -1, true), NOW);
        m.apply(new BedwarsTexts.TeamLine("B", "Blue", BedwarsTexts.Status.BED, -1, false), NOW);
        for (String p : new String[]{"Ann", "Bob"}) m.listed(p, "Blue", NOW);
        return m;
    }

    private static LiveTable.Row blue(IntelModel m, long now) {
        return LiveTable.rows(m, YOU, now).get(1);
    }

    private static void see(IntelModel m, String name, double x, long at) {
        m.seePlayer(name, "Blue", null, new Vec3(x, 64, 0), 20f, at);
    }

    @Test
    void aTeamIsShownAsItStands() {
        IntelModel m = match();
        LiveTable.Row r = blue(m, NOW);
        assertEquals(LiveTable.Bed.UP, r.bed());
        assertEquals(2, r.in());
        assertEquals(2, r.total());
        assertEquals(-1, r.breakTicks()); // no bed measured yet
        assertNull(r.near());
        assertTrue(LiveTable.rows(m, YOU, NOW).get(0).yours());
        assertEquals(List.of(), LiveTable.rows(null, YOU, NOW));
    }

    @Test
    void deathsCountDownAndFinalsCountOut() {
        IntelModel m = match();
        m.apply(new BedwarsTexts.Event.Kill("Ann", "Me", "killed", false), NOW);
        assertEquals(1, blue(m, NOW + 1000).down());
        assertEquals(2, blue(m, NOW + 1000).in());
        assertEquals(0, blue(m, NOW + 60_000).down()); // long back
        m.apply(new BedwarsTexts.Event.Kill("Bob", "Me", "killed", true), NOW);
        assertEquals(1, blue(m, NOW + 1000).in());
        assertEquals(2, blue(m, NOW + 1000).total());
    }

    @Test
    void theSidebarsCountWinsOnceTheBedIsGone() {
        IntelModel m = match();
        m.apply(new BedwarsTexts.TeamLine("B", "Blue", BedwarsTexts.Status.NO_BED, 1, false), NOW);
        LiveTable.Row r = blue(m, NOW);
        assertEquals(LiveTable.Bed.GONE, r.bed());
        assertEquals(1, r.in());
        m.apply(new BedwarsTexts.TeamLine("B", "Blue", BedwarsTexts.Status.OUT, 0, false), NOW);
        assertEquals(LiveTable.Bed.OUT, blue(m, NOW).bed());
        assertEquals(0, blue(m, NOW).in());
        assertNull(blue(m, NOW).near());
    }

    @Test
    void someoneInViewBeatsANearerOldSighting() {
        IntelModel m = match();
        see(m, "Ann", 5, NOW - 12_000);
        assertEquals("Ann ~5 m, 12s ago", LiveTable.near(blue(m, NOW).near(), NOW));
        see(m, "Bob", 40, NOW);
        assertEquals("Bob 40 m", LiveTable.near(blue(m, NOW).near(), NOW));
    }

    @Test
    void theCoverIsReadFromTheInsideOut() {
        BedDefence.Layers l = new BedDefence.Layers(List.of(Map.of("minecraft:obsidian", 7, "minecraft:blue_wool", 1),
                Map.of("minecraft:blue_wool", 15), Map.of("minecraft:end_stone", 3)), List.of(0, 3, 30));
        assertEquals("Obsidian + Wool", LiveTable.cover(l));
        assertEquals("", LiveTable.cover(new BedDefence.Layers(List.of(Map.of()), List.of(8))));
        assertEquals("Wood", LiveTable.shortName("minecraft:dark_oak_planks"));
        assertEquals("End Stone", LiveTable.shortName("minecraft:end_stone"));
    }

    @Test
    void theBreakTimeIsShownWhileTheBedStands() {
        IntelModel m = match();
        m.seeBed("Blue", new BlockPos(50, 64, 0), new BedDefence.Layers(List.of(Map.of()), List.of(8)), NOW);
        m.seeBreakTime("Blue", 94, NOW);
        assertEquals(94, blue(m, NOW).breakTicks());
        assertEquals("4.7 s", LiveTable.breakTime(94));
        assertEquals("open", LiveTable.breakTime(0));
        assertEquals("12 s", LiveTable.breakTime(240));
        assertEquals("", LiveTable.breakTime(-1));
        m.apply(new BedwarsTexts.TeamLine("B", "Blue", BedwarsTexts.Status.NO_BED, 2, false), NOW);
        assertEquals(-1, blue(m, NOW).breakTicks());
    }

    @Test
    void enemiesAtYourBedComeFirst() {
        IntelModel m = match();
        m.seeBed("Red", new BlockPos(0, 64, 0), null, NOW);
        m.seeGenerator(new BedwarsTexts.Hologram("Diamond", 2, 12), new BlockPos(30, 64, 0), NOW);
        see(m, "Ann", 60, NOW);
        assertEquals(1, LiveTable.alerts(m, NOW).size());
        see(m, "Bob", 9.5, NOW);
        List<LiveTable.Alert> a = LiveTable.alerts(m, NOW + 500);
        assertEquals("Bob (Blue) is 9 m from your bed", a.get(0).text());
        assertTrue(a.get(0).danger());
        assertEquals("Diamond II in 0:12", a.get(1).text());
        assertFalse(a.get(1).danger());
        // gone from view, and past its countdown: neither is known any more
        assertEquals(List.of(), LiveTable.alerts(m, NOW + 20_000));
    }

    @Test
    void sightingsBetweenSamplesKeepAveragesAsTheyWere() {
        IntelModel m = match();
        m.seePlayer("Ann", "Blue", null, null, YOU, 0f, 10f, NOW, true);
        m.seePlayer("Ann", "Blue", null, null, new Vec3(3, 64, 0), 0f, 20f, NOW + 100, false);
        PlayerIntel p = m.player("Ann");
        assertEquals(1, p.posSamples);
        assertEquals(1, p.healthSamples);
        assertEquals(20f, p.health.value());
        assertEquals(3, p.pos.value().x);
    }
}
