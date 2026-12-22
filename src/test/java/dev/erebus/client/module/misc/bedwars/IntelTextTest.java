package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Event;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.NextEvent;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class IntelTextTest {
    @Test
    void eventsReadAsShortLines() {
        assertEquals("Red bed broken by Alex", IntelText.event(new Event.BedBroken("Red", "Alex")));
        assertEquals("Your bed broken by Alex", IntelText.event(new Event.BedBroken(null, "Alex")));
        assertEquals("Alex killed Sam", IntelText.event(new Event.Kill("Sam", "Alex", "killed", false)));
        assertEquals("Alex fireballed Sam · FINAL",
                IntelText.event(new Event.Kill("Sam", "Alex", "fireball", true)));
        assertEquals("Sam fell into the void", IntelText.event(new Event.Kill("Sam", null, "void", false)));
        assertEquals("Alex knocked Sam into the void",
                IntelText.event(new Event.Kill("Sam", "Alex", "knock", false)));
        assertEquals("Sam was killed by Red's BedBug",
                IntelText.event(new Event.Kill("Sam", "Red's BedBug", "bedbug", false)));
        assertEquals("Sam disconnected while fighting Alex · FINAL",
                IntelText.event(new Event.Kill("Sam", "Alex", "disconnected", true)));
        assertEquals("Red team eliminated", IntelText.event(new Event.TeamOut("Red")));
        assertEquals("Sam bought Fire Charge", IntelText.event(new Event.Upgrade("Sam", "Fire Charge")));
        assertEquals("Sam collected 2 Emeralds", IntelText.event(new Event.Pickup("Sam", "2 Emeralds")));
        assertEquals("Diamond generators upgraded to tier II",
                IntelText.event(new Event.GeneratorTier("Diamond", 2)));
        assertEquals("Alarm trap triggered by Sam (Red)",
                IntelText.event(new Event.Trap("Alarm trap", "Sam", "Red")));
    }

    @Test
    void countdownTicksFromTheLastReading() {
        NextEvent ev = new NextEvent("Diamond II", 125);
        assertEquals("2:05", IntelText.countdown(ev, 10_000, 10_000));
        assertEquals("1:55", IntelText.countdown(ev, 10_000, 20_000));
        assertEquals("0:00", IntelText.countdown(ev, 10_000, 500_000));
        assertEquals("7:32", IntelText.clock(452));
    }

    @Test
    void generatorLabelShowsFreshCountdownOrAge() {
        GeneratorIntel g = new GeneratorIntel("Emerald", new BlockPos(0, 64, 0));
        g.tier = 2;
        g.seconds = 30;
        g.seenAt = 1_000;
        assertEquals("Emerald II · 0:20", IntelText.generator(g, 11_000));
        g.seenAt = 1_000;
        assertTrue(IntelText.generator(g, 40_000).startsWith("Emerald II · seen "), IntelText.generator(g, 40_000));
        g.seconds = -1;
        assertEquals("Emerald II · next ?", IntelText.generator(g, 2_000));
    }

    @Test
    void generatorCountdownRunsDownAndStopsAtZero() {
        GeneratorIntel g = new GeneratorIntel("Diamond", new BlockPos(5, 70, 5));
        g.seconds = 12;
        g.seenAt = 100_000;
        assertEquals(12, g.remaining(100_500));
        assertEquals(7, g.remaining(105_000));
        assertEquals(0, g.remaining(200_000));
    }

    @Test
    void ownChatLinesAreCreditedToYou() {
        assertEquals("&aTester picked up &b2 Emeralds",
                BedwarsTexts.selfLine("&aYou picked up &b2 Emeralds", "Tester"));
        Event picked = BedwarsTexts.chat(BedwarsTexts.selfLine("You found 2 Emeralds", "Tester"),
                Set.of("Tester", "Alex"));
        assertTrue(picked instanceof Event.Pickup);
        assertEquals("Tester", ((Event.Pickup) picked).player());
        assertEquals("2 Emeralds", ((Event.Pickup) picked).item());
        assertEquals("Alex bought Wool", BedwarsTexts.selfLine("Alex bought Wool", "Tester"));
        assertEquals("You", BedwarsTexts.selfLine("You", "Tester"));
        assertEquals("You bought Wool", BedwarsTexts.selfLine("You bought Wool", null));
    }

    @Test
    void modeNamesFitOneToFourPlayerTeams() {
        assertEquals("Solo", IntelText.modeName(1, 1));
        assertEquals("Doubles", IntelText.modeName(2, 4));
        assertEquals("Triples", IntelText.modeName(3, 6));
        assertEquals("Squads", IntelText.modeName(4, 8));
        assertEquals("", IntelText.modeName(1, 0));
    }

    @Test
    void romanAndDistance() {
        assertEquals("I", IntelText.roman(1));
        assertEquals("IV", IntelText.roman(4));
        assertEquals("7", IntelText.roman(7));
        assertEquals("34m", IntelText.distance(34.2));
        assertEquals("1.2k", IntelText.distance(1234));
    }
}
