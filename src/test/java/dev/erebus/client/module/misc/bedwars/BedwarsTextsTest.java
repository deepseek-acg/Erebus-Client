package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Event;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Status;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.TeamLine;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BedwarsTextsTest {
    private static final Set<String> KNOWN = Set.of("Sam", "Sam2", "Alex", "Steve");

    private static Event.Kill kill(String line) {
        Event e = BedwarsTexts.chat(line, KNOWN);
        assertNotNull(e, line);
        return assertInstanceOf(Event.Kill.class, e);
    }

    @Test
    void teamLineAlive() {
        TeamLine l = BedwarsTexts.teamLine("&cR&f Red: &a&l✓");
        assertNotNull(l);
        assertEquals("R", l.letter());
        assertEquals("Red", l.team());
        assertEquals(Status.BED, l.status());
        assertEquals(-1, l.playersLeft());
        assertFalse(l.yours());
    }

    @Test
    void teamLineBroken() {
        TeamLine l = BedwarsTexts.teamLine("&9B&f Blue: &a3");
        assertNotNull(l);
        assertEquals("Blue", l.team());
        assertEquals(Status.NO_BED, l.status());
        assertEquals(3, l.playersLeft());
        assertFalse(l.yours());
    }

    @Test
    void teamLineOutAndYours() {
        TeamLine l = BedwarsTexts.teamLine("&aG&f Green: &c&l✘&7 YOU");
        assertNotNull(l);
        assertEquals("G", l.letter());
        assertEquals("Green", l.team());
        assertEquals(Status.OUT, l.status());
        assertTrue(l.yours());
        // a line that is not a team line gives nothing
        assertNull(BedwarsTexts.teamLine("&eSome other line"));
        assertNull(BedwarsTexts.teamLine("Red: maybe"));
    }

    @Test
    void nextEventParses() {
        BedwarsTexts.NextEvent e = BedwarsTexts.nextEvent("&fDiamond II in &a04:59");
        assertNotNull(e);
        assertEquals("Diamond II", e.name());
        assertEquals(299, e.seconds());
        BedwarsTexts.NextEvent b = BedwarsTexts.nextEvent("&cBed Destruction in &a00:30");
        assertNotNull(b);
        assertEquals("Bed Destruction", b.name());
        assertEquals(30, b.seconds());
        assertNull(BedwarsTexts.nextEvent("&fSomething else in &a04:59"));
        assertNull(BedwarsTexts.nextEvent("&fDiamond II soon"));
    }

    @Test
    void bedBroken() {
        Event e = BedwarsTexts.chat("&c&lBED DESTRUCTION > &eBlue Bed was &f&ldestroyed by &aSteve&e!", KNOWN);
        Event.BedBroken b = assertInstanceOf(Event.BedBroken.class, e);
        assertEquals("Blue", b.team());
        assertEquals("Steve", b.by());
    }

    @Test
    void bedBrokenVictim() {
        Event e = BedwarsTexts.chat("&c&lBED DESTRUCTION > &fYour bed was &f&ldestroyed by &aSteve&e!", KNOWN);
        Event.BedBroken b = assertInstanceOf(Event.BedBroken.class, e);
        assertNull(b.team());
        assertEquals("Steve", b.by());
    }

    @Test
    void killForms() {
        Event.Kill k = kill("&aSam &7was killed by &cAlex&7.");
        assertEquals("Sam", k.victim());
        assertEquals("Alex", k.killer());
        assertEquals("killed", k.cause());
        assertFalse(k.fin());

        k = kill("&aSam &7fell into the void.");
        assertEquals("Sam", k.victim());
        assertNull(k.killer());
        assertEquals("void", k.cause());

        k = kill("&aSam &7was knocked into the void by &cAlex&7.");
        assertEquals("Alex", k.killer());
        assertEquals("knock", k.cause());

        k = kill("&aSam &7was pushed by &cAlex&7.");
        assertEquals("pushed", k.cause());
        assertEquals("Alex", k.killer());

        k = kill("&aSam &7was hit off by a love bomb from &cAlex&7.");
        assertEquals("love bomb", k.cause());
        assertEquals("Alex", k.killer());

        k = kill("&aSam &7was hit off by a bomb.");
        assertNull(k.killer());
        assertEquals("bomb", k.cause());

        k = kill("&aSam &7was shoot by &cAlex&7!");
        assertEquals("shot", k.cause());
        assertEquals("Alex", k.killer());

        k = kill("&aSam &7was killed by &cRed&7's BedBug!");
        assertEquals("bedbug", k.cause());
        assertEquals("Red's BedBug", k.killer());

        k = kill("&aSam &7was killed by &cRed&7's Iron Golem!");
        assertEquals("golem", k.cause());
        assertEquals("Red's Iron Golem", k.killer());

        k = kill("&aSam &7died.");
        assertNull(k.killer());
        assertEquals("died", k.cause());
    }

    @Test
    void killFormsFinal() {
        for (String line : new String[]{
                "&aSam &7was killed by &cAlex&7. &r&c&lFINAL KILL!",
                "&aSam &7fell into the void. &r&c&lFINAL KILL!",
                "&aSam &7was knocked into the void by &cAlex&7. &r&c&lFINAL KILL!",
                "&aSam &7was pushed by &cAlex&7. &r&c&lFINAL KILL!",
                "&aSam &7was hit off by a love bomb from &cAlex&7. &r&c&lFINAL KILL!",
                "&aSam &7was hit off by a bomb. &r&c&lFINAL KILL!",
                "&aSam &7was shoot by &cAlex&7! &r&c&lFINAL KILL!",
                "&aSam &7was killed by &cRed&7's BedBug! &r&c&lFINAL KILL!",
                "&aSam &7was killed by &cRed&7's Iron Golem! &r&c&lFINAL KILL!",
                "&aSam &7died. &r&c&lFINAL KILL!"}) {
            assertTrue(kill(line).fin(), line);
            assertEquals("Sam", kill(line).victim(), line);
        }
    }

    @Test
    void teamOut() {
        Event e = BedwarsTexts.chat("&c&lTEAM ELIMINATED > &cRed Team has been eliminated!", KNOWN);
        Event.TeamOut t = assertInstanceOf(Event.TeamOut.class, e);
        assertEquals("Red", t.team());
    }

    @Test
    void upgrade() {
        Event e = BedwarsTexts.chat("&aSam purchased &r&6Sharpened Swords&a.", KNOWN);
        Event.Upgrade u = assertInstanceOf(Event.Upgrade.class, e);
        assertEquals("Sam", u.player());
        assertEquals("Sharpened Swords", u.name());
    }

    @Test
    void generatorTier() {
        Event e = BedwarsTexts.chat("&bDiamond Generators have been upgraded to Tier &cIII", KNOWN);
        Event.GeneratorTier g = assertInstanceOf(Event.GeneratorTier.class, e);
        assertEquals("Diamond", g.type());
        assertEquals(3, g.tier());
        Event e2 = BedwarsTexts.chat("&2Emerald Generators have been upgraded to Tier &cII", KNOWN);
        assertEquals(2, assertInstanceOf(Event.GeneratorTier.class, e2).tier());
    }

    @Test
    void trapForms() {
        Event e = BedwarsTexts.chat("&c&lAlarm trap set off by &aSam from &cRed team!", KNOWN);
        Event.Trap t = assertInstanceOf(Event.Trap.class, e);
        assertEquals("Alarm trap", t.trap());
        assertEquals("Sam", t.byPlayer());
        assertEquals("Red", t.byTeam());
        Event e2 = BedwarsTexts.chat("&c&lMiner Fatigue trap was set off!", KNOWN);
        Event.Trap t2 = assertInstanceOf(Event.Trap.class, e2);
        assertEquals("Miner Fatigue trap", t2.trap());
        assertNull(t2.byPlayer());
        assertNull(t2.byTeam());
    }

    @Test
    void hologramParses() {
        BedwarsTexts.Hologram h = BedwarsTexts.hologram(
                List.of("&bDiamond", "&7Tier &cII", "&7Spawns in &a45 seconds"));
        assertNotNull(h);
        assertEquals("Diamond", h.type());
        assertEquals(2, h.tier());
        assertEquals(45, h.seconds());
        BedwarsTexts.Hologram e = BedwarsTexts.hologram(
                List.of("&2Emerald", "&7Tier &cIII", "&7Spawns in &a5 seconds"));
        assertNotNull(e);
        assertEquals("Emerald", e.type());
        assertEquals(3, e.tier());
        assertEquals(5, e.seconds());
        assertNull(BedwarsTexts.hologram(List.of("&7Some other sign", "&7It's a sign")));
    }

    @Test
    void longestKnownNameWins() {
        Event.Kill k = kill("&aSam2 &7was killed by &cSam&7.");
        assertEquals("Sam2", k.victim());
        assertEquals("Sam", k.killer());
        k = kill("&aSam &7was killed by &cSam2&7. &r&c&lFINAL KILL!");
        assertEquals("Sam", k.victim());
        assertEquals("Sam2", k.killer());
        assertTrue(k.fin());
        // a killer nobody has heard of is kept as the server wrote it
        k = kill("&aSam &7was killed by &cStranger&7.");
        assertEquals("Stranger", k.killer());
        // a victim nobody has heard of may be the start of what a player typed
        assertNull(BedwarsTexts.chat("&aStranger &7was knocked into the void by &cAlex&7.", KNOWN));
    }

    @Test
    void unknownLinesAreIgnored() {
        assertNull(BedwarsTexts.chat("&eUnknown language line with no known shape", KNOWN));
        assertNull(BedwarsTexts.chat("&aSam says hello", KNOWN));
        assertNull(BedwarsTexts.chat("", KNOWN));
        assertNull(BedwarsTexts.chat("&cBED DESTRUCTION > &eBlue bed broken", KNOWN));
        assertNull(BedwarsTexts.chat("&aSam was teleported by &cAlex.", KNOWN));
    }

    @Test
    void privateMessagesAreNotDeaths() {
        assertNull(BedwarsTexts.chat("&7[Nicky -> me] &fSam died. FINAL KILL!", KNOWN));
        assertNull(BedwarsTexts.chat("[me -> Nicky] Sam was killed by Alex.", KNOWN));
        assertEquals("Sam", kill("[VIP] Sam died. FINAL KILL!").victim());
    }

    @Test
    void aSenderInFrontOfABedLineIsNoTeam() {
        assertNull(BedwarsTexts.chat("Nick: bed was gone by now", KNOWN));
        assertNull(BedwarsTexts.chat("&7Nick&8: &fbed was destroyed by Steve", KNOWN));
        Event e = BedwarsTexts.chat("Red Bed was iced by Steve!", KNOWN);
        assertEquals("Red", assertInstanceOf(Event.BedBroken.class, e).team());
    }

    @Test
    void coloursAndSpacingTolerated() {
        assertEquals("Red", BedwarsTexts.teamLine("§c§lR§f   Red§7:   §a✓").team());
        Event e = BedwarsTexts.chat("§c§lBED DESTRUCTION§7 > §eBlue  Bed was §f§ldestroyed by §aSteve§7!",
                KNOWN);
        assertEquals("Blue", assertInstanceOf(Event.BedBroken.class, e).team());
        Event.Kill k = kill("§aSam§7   was   killed   by   §cAlex§7.");
        assertEquals("Sam", k.victim());
        assertEquals("Alex", k.killer());
        BedwarsTexts.NextEvent n = BedwarsTexts.nextEvent("§fEmerald III  in  §a01:05");
        assertNotNull(n);
        assertEquals(65, n.seconds());
    }
}
