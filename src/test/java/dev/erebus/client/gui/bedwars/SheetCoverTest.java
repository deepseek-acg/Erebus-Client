package dev.erebus.client.gui.bedwars;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SheetCoverTest {
    private static final int[] DOSSIER = {18, 50, 300, 200};

    @Test
    void whatLiesUnderAnOpenViewIsCovered() {
        assertTrue(SheetCover.covers(18, 50, DOSSIER, null, null, null));
        assertTrue(SheetCover.covers(317, 249, null, null, DOSSIER, null));
        assertFalse(SheetCover.covers(17, 60, DOSSIER, null), "the map beside it stays usable");
        assertFalse(SheetCover.covers(318, 60, DOSSIER, null));
        assertFalse(SheetCover.covers(60, 250, DOSSIER, null));
    }

    @Test
    void aFullScreenViewCoversTheRosterAndTheCloseButtonToo() {
        int[] full = {0, 0, 640, 360};
        assertTrue(SheetCover.covers(600, 200, null, full));
        assertTrue(SheetCover.covers(620, 15, null, full));
    }

    @Test
    void nothingIsCoveredWithNoViewOpen() {
        assertFalse(SheetCover.covers(100, 100));
        assertFalse(SheetCover.covers(100, 100, null, null, null, null));
    }
}
