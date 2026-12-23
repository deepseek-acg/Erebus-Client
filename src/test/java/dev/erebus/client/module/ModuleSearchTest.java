package dev.erebus.client.module;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleSearchTest {
    private static int rank(String name, String query) {
        return ModuleSearch.rank(name, new String[]{"Water Catch"}, "Crystals & anchors", "Combat",
                "Places and breaks end crystals.", query);
    }

    @Test
    void betterMatchesComeFirst() {
        int start = rank("Crystal Aura", "crys"), word = rank("Anti Crystal", "crys"), inside = rank("Anti Crystal", "ystal"),
                group = rank("CPvP Tweaks", "anchors"), text = rank("CPvP Tweaks", "breaks");
        assertTrue(start < word && word < inside && inside < group && group < text,
                start + " " + word + " " + inside + " " + group + " " + text);
    }

    @Test
    void initialsFindAModule() {
        assertTrue(rank("Crystal Aura", "ca") >= 0);
        assertTrue(rank("Crystal Aura", "ca") < rank("Auto Hit Crystal", "ca"), "initials beat letters in the text");
        assertTrue(rank("Crystal Aura", "ca") < rank("Pearl Catch", "ca"), "the whole of them beats the start of a word");
        assertTrue(rank("Auto P-Crit", "apc") >= 0);
        assertTrue(rank("Anti D-Tap", "dtap") >= 0, "a dash or a space may be left out");
    }

    @Test
    void oldNamesStillMatch() {
        assertTrue(rank("Auto MLG", "water") >= 0);
        assertTrue(rank("Auto MLG", "water") > rank("Water Walk", "water"));
    }

    /** The test description says "breaks": a query from the middle of a word there would find half the modules. */
    @Test
    void aDescriptionOnlyMatchesFromTheStartOfAWord() {
        assertTrue(rank("Crystal Aura", "brea") >= 0);
        assertEquals(-1, rank("Crystal Aura", "reaks"));
    }

    @Test
    void nothingInCommonIsNoMatch() {
        assertEquals(-1, rank("Crystal Aura", "scaffold"));
    }
}
