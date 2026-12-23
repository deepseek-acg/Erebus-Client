package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HotbarUseTest {
    @Test
    void takingAnItemOutCountsEachTime() {
        HotbarUse.Counter<String> c = new HotbarUse.Counter<>();
        for (int i = 0; i < 5; i++) {
            c.held("sword");
            c.held("pearl");
        }
        c.held(null);
        c.held("blocks");
        assertTrue(c.of("pearl") > c.of("blocks"));
        assertEquals(1 + 1.0 / HotbarUse.HELD_WORTH, c.of("blocks"), 1e-9);
    }

    @Test
    void timeInHandCountsToo() {
        HotbarUse.Counter<String> c = new HotbarUse.Counter<>();
        for (int i = 0; i < 3 * HotbarUse.HELD_WORTH; i++) c.held("bow");
        assertEquals(4, c.of("bow"), 1e-9);
        assertEquals(0, c.of("never"), 1e-9);
    }
}
