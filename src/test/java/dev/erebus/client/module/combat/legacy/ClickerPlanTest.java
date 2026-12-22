package dev.erebus.client.module.combat.legacy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when Clicker's click goes out, and which clicks only swing the arm. */
class ClickerPlanTest {
    @Test
    void theClickAfterAWindowDoesNotWaitForTheRhythm() {
        assertTrue(ClickerPlan.timed(true, true, 0));   // it was shut, and a click counts again from this tick
        assertFalse(ClickerPlan.timed(true, true, 1));  // one tick early does nothing
        assertFalse(ClickerPlan.timed(true, false, 0)); // never shut for them: the rhythm's own click
        assertFalse(ClickerPlan.timed(false, true, 0)); // the setting is off
    }

    @Test
    void aClickIntoYourOwnWindowIsWasted() {
        assertTrue(ClickerPlan.wasted(5, false, false));
        assertFalse(ClickerPlan.wasted(0, false, false));
        assertFalse(ClickerPlan.wasted(5, true, false)); // a crit beats the normal hit that opened it
        assertTrue(ClickerPlan.wasted(5, true, true));   // but not another crit
    }

    @Test
    void oneSpareClickCoversAHitThatWasTooEarly() {
        assertTrue(ClickerPlan.spare(true, 1, true));
        assertTrue(ClickerPlan.spare(true, 2, true));
        assertFalse(ClickerPlan.spare(true, 0, true));  // the same tick: the first one hasn't even left
        assertFalse(ClickerPlan.spare(true, 1, false)); // already used
        assertFalse(ClickerPlan.spare(false, 1, true)); // the answer is here: the hit landed
    }
}
