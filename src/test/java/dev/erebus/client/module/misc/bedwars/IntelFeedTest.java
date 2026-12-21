package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class IntelFeedTest {
    @Test
    void teamFromPrefix() {
        assertEquals("Red", IntelFeed.teamOf("&cRed "));
        assertEquals("Blue", IntelFeed.teamOf("§9Blue | "));
        assertEquals("Green", IntelFeed.teamOf("&aGreen&7: "));
        assertNull(IntelFeed.teamOf(""));
        assertNull(IntelFeed.teamOf("&7"));
        assertNull(IntelFeed.teamOf(null));
    }

    @Test
    void bedColourMatchesTeamName() {
        List<String> teams = List.of("Red", "Blue", "Green", "Aqua");
        assertEquals("Red", IntelFeed.bedTeam("minecraft:red_bed", teams));
        assertEquals("Blue", IntelFeed.bedTeam("minecraft:blue_bed", teams));
        // bed colours that differ from the team name
        assertEquals("Green", IntelFeed.bedTeam("minecraft:lime_bed", teams));
        assertEquals("Aqua", IntelFeed.bedTeam("minecraft:light_blue_bed", teams));
        // case does not matter
        assertEquals("red", IntelFeed.bedTeam("minecraft:red_bed", List.of("red")));
    }

    @Test
    void unknownBedColourUnassigned() {
        List<String> teams = List.of("Red", "Blue");
        assertNull(IntelFeed.bedTeam("minecraft:black_bed", teams));
        assertNull(IntelFeed.bedTeam("minecraft:purple_bed", teams));
        assertNull(IntelFeed.bedTeam("minecraft:stone", teams));
        assertNull(IntelFeed.bedTeam("minecraft:lime_bed", teams));
        assertNull(IntelFeed.bedTeam(null, teams));
    }
}
