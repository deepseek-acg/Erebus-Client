package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class TeamColorsTest {
    @Test
    void coloursByNameAndAlias() {
        assertEquals(TeamColors.of("Red"), TeamColors.of("red"));
        assertEquals(TeamColors.of("Aqua"), TeamColors.of("Light Blue"));
        assertEquals(TeamColors.of("Aqua"), TeamColors.of("Cyan"));
        assertEquals(TeamColors.of("Green"), TeamColors.of("Lime"));
        assertEquals(TeamColors.of("Gray"), TeamColors.of("Silver"));
        assertEquals(TeamColors.of("Gray"), TeamColors.of("Grey"));
        assertNotEquals(TeamColors.of("Red"), TeamColors.of("Blue"));
        assertEquals(TeamColors.UNKNOWN, TeamColors.of("Team 7"));
        assertEquals(TeamColors.UNKNOWN, TeamColors.of(null));
    }

    @Test
    void bedDyeAliases() {
        assertEquals("red", TeamColors.bedDye("Red"));
        assertEquals("light_blue", TeamColors.bedDye("Aqua"));
        assertEquals("lime", TeamColors.bedDye("Green"));
        assertEquals("lime", TeamColors.bedDye("Lime"));
        assertEquals("gray", TeamColors.bedDye("Grey"));
        assertEquals("light_gray", TeamColors.bedDye("Light Gray"));
        assertNull(TeamColors.bedDye("Mystery"));
    }

    @Test
    void initialFindsFirstLetterOrDigit() {
        assertEquals("R", TeamColors.initial("red"));
        assertEquals("7", TeamColors.initial(" 7up"));
        assertEquals("?", TeamColors.initial(""));
        assertEquals("?", TeamColors.initial(null));
    }
}
