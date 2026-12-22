package dev.erebus.client.module.combat.legacy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: how long Combo's tap lasts. */
class ComboPlanTest {
    @Test
    void alwaysLastsItsShortEnd() {
        assertFalse(ComboPlan.tapOver(0, 2, 5, 3.5, 2.6, 9));
        assertFalse(ComboPlan.tapOver(1, 2, 5, 3.5, 2.6, 8));
        assertTrue(ComboPlan.tapOver(2, 2, 5, 3.5, 2.6, 7)); // far enough already
    }

    @Test
    void goesOnWhileTheyAreTooNear() {
        assertFalse(ComboPlan.tapOver(3, 1, 5, 2.0, 2.6, 7));
        assertTrue(ComboPlan.tapOver(3, 1, 5, 2.6, 2.6, 7));
        assertTrue(ComboPlan.tapOver(5, 1, 5, 2.0, 2.6, 5)); // the long end
    }

    @Test
    void endsInTimeForTheNextHit() {
        assertTrue(ComboPlan.tapOver(4, 1, 8, 1.5, 2.6, 2)); // the sprint needs these ticks to come back
        assertTrue(ComboPlan.tapOver(1, 3, 8, 1.5, 2.6, 0)); // the hit never landed: carry on at once
        assertFalse(ComboPlan.tapOver(4, 1, 8, 1.5, 2.6, 3));
    }
}
