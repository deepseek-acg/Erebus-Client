package dev.erebus.client.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkStampsSeenTest {
    @Test
    void dueUntilScannedAtThatStamp() {
        ChunkStamps.Seen s = new ChunkStamps.Seen();
        assertTrue(s.due(1, 5), "never scanned");
        s.scanned(1, 5);
        assertFalse(s.due(1, 5), "nothing changed since");
        assertTrue(s.due(1, 6), "changed since");
        assertTrue(s.due(2, 5), "another chunk");
    }

    @Test
    void unloadedIsAlwaysDue() {
        ChunkStamps.Seen s = new ChunkStamps.Seen();
        s.scanned(1, 0);
        assertTrue(s.due(1, 0), "a chunk that isn't loaded has no stamp to trust");
    }

    @Test
    void settingsAndDroppedChunksMakeItDueAgain() {
        ChunkStamps.Seen s = new ChunkStamps.Seen();
        s.settings(7);
        s.scanned(1, 5);
        s.scanned(2, 5);
        s.settings(7);
        assertFalse(s.due(1, 5), "same settings");
        s.retain(k -> k == 1);
        assertFalse(s.due(1, 5));
        assertTrue(s.due(2, 5), "dropped by the scanner: scanned again when it comes back");
        s.settings(8);
        assertTrue(s.due(1, 5), "settings changed");
    }
}
