package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Texts and colours of servers close to BedWars1058: case, wording, symbols, prefixes and colour aliases. */
class BedwarsVariantsTest {
    @Test
    void teamLinesAcceptYouInAnyCaseAndBrackets() {
        var tl = BedwarsTexts.teamLine("&cR &cRed&7: &c✓ &7[You]");
        assertEquals("Red", tl.team());
        assertEquals(BedwarsTexts.Status.BED, tl.status());
        assertTrue(tl.yours());
        var two = BedwarsTexts.teamLine("B Blue: 2 (YOU)");
        assertEquals(BedwarsTexts.Status.NO_BED, two.status());
        assertEquals(2, two.playersLeft());
        assertEquals(BedwarsTexts.Status.OUT, BedwarsTexts.teamLine("G Green: ✗").status());
        assertEquals(BedwarsTexts.Status.OUT, BedwarsTexts.teamLine("Y Yellow: ☒").status());
        assertEquals(BedwarsTexts.Status.BED, BedwarsTexts.teamLine("A Aqua: ☑").status());
    }

    @Test
    void nextEventTakesExtraTiers() {
        assertEquals("Diamond IV", BedwarsTexts.nextEvent("Diamond IV in 3:05").name());
        assertEquals(185, BedwarsTexts.nextEvent("Diamond IV in 3:05").seconds());
        assertEquals("Emerald II", BedwarsTexts.nextEvent("emerald ii in 0:30").name());
    }

    @Test
    void chatTakesAlternativeWordings() {
        var broken = (BedwarsTexts.Event.BedBroken) BedwarsTexts.chat("Red Bed was destroyed by Alex!", Set.of());
        assertEquals("Red", broken.team());
        var own = (BedwarsTexts.Event.BedBroken) BedwarsTexts.chat("BED DESTRUCTION > Your bed was broken by Alex!",
                Set.of());
        assertNull(own.team());
        var out = (BedwarsTexts.Event.TeamOut) BedwarsTexts.chat("Blue Team has been defeated!", Set.of());
        assertEquals("Blue", out.team());
        var k = (BedwarsTexts.Event.Kill) BedwarsTexts.chat("Alex was fireballed by Sam. FINAL KILL!",
                Set.of("Alex", "Sam"));
        assertEquals("Sam", k.killer());
        assertEquals("fireball", k.cause());
        assertTrue(k.fin());
        assertEquals("shot", ((BedwarsTexts.Event.Kill) BedwarsTexts.chat("Alex was shot by Sam.",
                Set.of("Alex", "Sam"))).cause());
        var slain = (BedwarsTexts.Event.Kill) BedwarsTexts.chat("Alex was slain by Sam.",
                Set.of("Alex", "Sam"));
        assertEquals("killed", slain.cause());
        var up = (BedwarsTexts.Event.Upgrade) BedwarsTexts.chat("Alex bought Sharpness.", Set.of("Alex"));
        assertEquals("Sharpness", up.name());
        var gen = (BedwarsTexts.Event.GeneratorTier) BedwarsTexts.chat(
                "diamond generators have been upgraded to tier 3", Set.of());
        assertEquals("Diamond", gen.type());
        assertEquals(3, gen.tier());
    }

    @Test
    void trapsWithAndWithoutTeamWork() {
        var t = (BedwarsTexts.Event.Trap) BedwarsTexts.chat("Trap was triggered by Alex from Red team!",
                Set.of("Alex"));
        assertEquals("Alex", t.byPlayer());
        assertEquals("Red", t.byTeam());
        var bare = (BedwarsTexts.Event.Trap) BedwarsTexts.chat("Mining Fatigue was set off!", Set.of());
        assertEquals("Mining Fatigue", bare.trap());
        assertNull(bare.byPlayer());
    }

    @Test
    void hologramsTakeSingleLineTierAndSpawning() {
        var h = BedwarsTexts.hologram(List.of("Emerald III", "Spawning in 5s"));
        assertEquals("Emerald", h.type());
        assertEquals(3, h.tier());
        assertEquals(5, h.seconds());
        var plain = BedwarsTexts.hologram(List.of("Diamond", "Tier II", "Spawns in 12 seconds"));
        assertEquals(2, plain.tier());
        assertEquals(12, plain.seconds());
        assertFalse(plain.seconds() < 0);
    }

    @Test
    void bedColourAliasesWorkBothWays() {
        assertEquals("Aqua", IntelFeed.bedTeam("minecraft:light_blue_bed", List.of("Aqua")));
        assertEquals("Aqua", IntelFeed.bedTeam("minecraft:cyan_bed", List.of("Aqua")));
        assertEquals("Green", IntelFeed.bedTeam("minecraft:lime_bed", List.of("Green")));
        assertEquals("Grey", IntelFeed.bedTeam("minecraft:gray_bed", List.of("Grey")));
        assertEquals("Lime", IntelFeed.bedTeam("minecraft:lime_bed", List.of("Lime")));
        assertNull(IntelFeed.bedTeam("minecraft:red_bed", List.of("Blue")));
        assertEquals("Red", IntelFeed.teamOf("&c[Red]"));
    }
}
