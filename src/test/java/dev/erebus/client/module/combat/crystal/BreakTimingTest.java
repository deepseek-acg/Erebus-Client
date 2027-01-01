package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: whether a crystal is broken inside their hurt time or held until it is over. */
class BreakTimingTest {
    @Test
    void oneNowAndAFullOneLaterBeatOneFullOne() {
        // six ticks of hurt time left and the next crystal up in four: nothing is lost by breaking this one
        assertEquals(0, BreakTiming.late(100, 106, 2, 1));
        assertTrue(BreakTiming.early(4, 8, 8, 0, 0));
        assertTrue(BreakTiming.early(4, 8, 7, 0, 0), "they have moved a little off it by then");
    }

    @Test
    void aBlastThatAddsNothingIsHeld() {
        // the second crystal of two: what it does over the first one is close to nothing, and it would be wasted
        assertFalse(BreakTiming.early(0, 8, 8, 0, 0));
        assertFalse(BreakTiming.early(0.8f, 8, 8, 0, 0));
    }

    @Test
    void oneThatMakesTheFullOneLateHasToBeWorthIt() {
        // hurt time over in two ticks, the next crystal not up for six: the full blast comes four ticks late
        assertEquals(4, BreakTiming.late(100, 102, 4, 1));
        assertFalse(BreakTiming.early(2, 8, 8, 4, 0));
        assertTrue(BreakTiming.early(5, 8, 8, 4, 0));
    }

    @Test
    void theNextOneCanMissThem() {
        // they fly off it: by the next crystal there is little left here, so the one there is has to count
        assertFalse(BreakTiming.early(4, 8, 2, 0, 0));
        assertTrue(BreakTiming.early(4, 3, 0, 0, 0), "held, it would do less than it does now");
    }

    @Test
    void whatItCostsYouCounts() {
        assertTrue(BreakTiming.early(3, 8, 8, 0, 2));
        assertFalse(BreakTiming.early(3, 8, 8, 0, 6));
    }
}
