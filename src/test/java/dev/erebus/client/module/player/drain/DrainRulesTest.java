package dev.erebus.client.module.player.drain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DrainRulesTest {
    @Test
    void aSourceIsNewOnlyWhereItWasLookedAtAndWasntThere() {
        assertTrue(DrainRules.appeared(true, false, true));
        assertFalse(DrainRules.appeared(false, false, true), "a lake you walk up to was there all along");
        assertFalse(DrainRules.appeared(true, true, true), "the same source as before");
        assertFalse(DrainRules.appeared(true, false, false));
    }

    @Test
    void waterBetweenTwoSourcesOnSomethingSolidGrowsBack() {
        assertTrue(DrainRules.regrows(true, 2, true));
        assertFalse(DrainRules.regrows(true, 1, true));
        assertFalse(DrainRules.regrows(true, 3, false), "nothing underneath to hold it");
        assertFalse(DrainRules.regrows(false, 4, true), "lava never grows back");
    }

    @Test
    void emptyingABucketIsOneFullFewerAndOneEmptyMore() {
        assertTrue(DrainRules.emptied(1, 0, 0, 1));
        assertTrue(DrainRules.emptied(2, 1, 3, 4));
        assertFalse(DrainRules.emptied(1, 0, 1, 1), "a full bucket dropped, not emptied");
        assertFalse(DrainRules.emptied(0, 1, 1, 0), "a bucket filled");
    }

    @Test
    void chanceInPercent() {
        assertTrue(DrainRules.passes(0.0, 1));
        assertFalse(DrainRules.passes(0.5, 50));
        assertTrue(DrainRules.passes(0.49, 50));
        assertFalse(DrainRules.passes(0.0, 0));
        assertTrue(DrainRules.passes(0.999, 100));
    }
}
