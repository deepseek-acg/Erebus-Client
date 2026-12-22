package dev.erebus.client.module.render.bedesp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BedEspRulesTest {
    @Test
    void boxCoversFootAndHeadWhicheverWayItFaces() {
        var east = BedEspRules.boxOf(10, 64, 20, 1, 0);
        assertEquals(10, east.minX());
        assertEquals(12, east.maxX());
        assertEquals(20, east.minZ());
        assertEquals(21, east.maxZ());
        assertEquals(64 + BedEspRules.BED_HEIGHT, east.maxY());
        var west = BedEspRules.boxOf(10, 64, 20, -1, 0);
        assertEquals(9, west.minX());
        assertEquals(11, west.maxX());
    }

    @Test
    void coloursAndLabelsNameTheTeam() {
        assertEquals(0xB02E26, BedEspRules.colorOf("red"));
        assertEquals(0xFFFFFF, BedEspRules.colorOf("unknown"));
        assertEquals("Light Blue bed · 3 defence", BedEspRules.labelOf("light_blue", 3));
        assertEquals("Red bed · no defence", BedEspRules.labelOf("red", 0));
        assertEquals("Red bed", BedEspRules.labelOf("red", null));
    }

    @Test
    void defenceCountsOnlyLayersWithBlocks() {
        assertEquals(0, BedEspRules.defenceLayers(java.util.List.of(java.util.Map.of(), java.util.Map.of())));
        assertEquals(2, BedEspRules.defenceLayers(java.util.List.of(
                java.util.Map.of("minecraft:obsidian", 4), java.util.Map.of(),
                java.util.Map.of("minecraft:wool", 6), java.util.Map.of())));
    }

    @Test
    void ownBedMatchesColourAliases() {
        assertTrue(BedEspRules.own("light_blue", "Aqua"));
        assertTrue(BedEspRules.own("lime", "Green"));
        assertFalse(BedEspRules.own("red", "Blue"));
        assertFalse(BedEspRules.own("red", null));
    }

    @Test
    void showRespectsRangeAndEnemyOnly() {
        assertTrue(BedEspRules.show(false, true, 100, 10));
        assertFalse(BedEspRules.show(false, true, 101, 10));
        assertFalse(BedEspRules.show(true, true, 25, 10));
        assertTrue(BedEspRules.show(true, false, 25, 10));
    }

    @Test
    void aFreshStartScansAtOnceAndOftenWhileChunksComeIn() {
        assertTrue(BedEspRules.scanDue(1), "the first tick after switching on or changing world");
        assertTrue(BedEspRules.scanDue(21));
        assertFalse(BedEspRules.scanDue(22));
        int early = 0, later = 0;
        for (int t = 1; t <= 100; t++) if (BedEspRules.scanDue(t)) early++;
        for (int t = 1001; t <= 1100; t++) if (BedEspRules.scanDue(t)) later++;
        assertEquals(5, early);
        assertEquals(1, later);
    }
}
