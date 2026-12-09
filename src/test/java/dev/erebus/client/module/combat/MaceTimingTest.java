package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when a swing is answered, when it may be tried again, and the swap-back draw. */
class MaceTimingTest {

    @Test
    void aHealthDropOrANewHurtFlashAnswersTheSwing() {
        assertTrue(MaceTiming.answered(false, 20, 12, 0, 0, 2));
        assertTrue(MaceTiming.answered(false, 20, 20, 0, 10, 2)); // absorption took the health, the flash shows it
        assertTrue(MaceTiming.answered(true, 20, 20, 0, 0, 2));
        assertFalse(MaceTiming.answered(false, 20, 20, 0, 0, 2));
    }

    @Test
    void aFlashThatWasAlreadyRunningIsNotThisSwingsAnswer() {
        assertFalse(MaceTiming.answered(false, 20, 20, 8, 6, 2)); // fading from before the swing: someone else's hit
        assertFalse(MaceTiming.answered(false, 20, 20, 10, 8, 2));
        assertTrue(MaceTiming.answered(false, 20, 20, 8, 10, 1)); // reset by this swing's hit
        assertTrue(MaceTiming.answered(false, 20, 20, 10, 10, 1)); // a full flash set again inside its own window
    }

    @Test
    void aWhiffMayBeTriedOnceMoreAfterTheGrace() {
        assertTrue(MaceTiming.mayRetry(false, 1, 9, 8));
        assertFalse(MaceTiming.mayRetry(false, 1, 8, 8)); // still inside the grace: the answer may be on its way
        assertFalse(MaceTiming.mayRetry(true, 1, 20, 8)); // it landed, or there is nothing left to hit
        assertFalse(MaceTiming.mayRetry(false, 2, 20, 8)); // two swings is the whole allowance
    }

    @Test
    void theGraceGrowsWithThePingButIsCapped() {
        assertEquals(8, MaceTiming.grace(2));
        assertEquals(18, MaceTiming.grace(12)); // uncapped ping: a 600 ms answer is still waited for
        assertEquals(36, MaceTiming.grace(999));
        assertEquals(6, MaceTiming.grace(-3));
    }

    @Test
    void theSwapBackWaitCoversTheWholeRange() {
        assertEquals(2, MaceTiming.swapBack(2, 4, 0));
        assertEquals(3, MaceTiming.swapBack(2, 4, 0.5));
        assertEquals(4, MaceTiming.swapBack(2, 4, 0.999));
        assertEquals(2, MaceTiming.swapBack(2, 2, 0.7));
        assertEquals(1, MaceTiming.swapBack(0, 0, 0)); // never zero ticks
        assertEquals(4, MaceTiming.swapBack(4, 2, 1)); // reversed ends are still a range
    }

    @Test
    void theTurnStartsEarlierForABiggerTurn() {
        assertEquals(4, MaceTiming.aimWindow(30, 20, 0)); // two ticks of turning, two to spare
        assertEquals(7, MaceTiming.aimWindow(90, 20, 0));
        assertEquals(MaceTiming.MIN_WINDOW, MaceTiming.aimWindow(0, 20, 0)); // already on them: still a few ticks
        assertEquals(MaceTiming.MAX_WINDOW, MaceTiming.aimWindow(180, 5, 0)); // never most of the fall
        assertEquals(10, MaceTiming.aimWindow(90, 20, 3)); // a reaction pause comes on top
        assertEquals(MaceTiming.MAX_WINDOW, MaceTiming.aimWindow(Double.NaN, 0, -1));
    }
}
