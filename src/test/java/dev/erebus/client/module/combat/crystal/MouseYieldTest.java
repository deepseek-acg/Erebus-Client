package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: a flick is remembered until the aura takes its next spot, and keeps it out of the way for a moment. */
class MouseYieldTest {
    /** Idle ticks the aura stays out of the way. */
    private static int rest(MouseYield y) {
        int n = 0;
        while (y.rests()) n++;
        return n;
    }

    @Test
    void nothingIsPendingWithoutAFlick() {
        MouseYield y = new MouseYield();
        assertFalse(y.pending());
        assertFalse(y.rests());
    }

    @Test
    void aFlickStaysPendingHoweverLongTheCrystalTakes() {
        MouseYield y = new MouseYield();
        y.flick();
        // nothing counts down while the crystal in progress is seen through: only idle ticks ask rests()
        for (int tick = 0; tick < 50; tick++) assertTrue(y.pending());
        assertEquals(MouseYield.PAUSE, rest(y), "the full pause starts once the spot is let go of");
    }

    @Test
    void theNextSpotIsTurnedToAgain() {
        MouseYield y = new MouseYield();
        y.flick();
        rest(y);
        y.newSpot();
        assertFalse(y.pending());
    }

    @Test
    void aWeaponHitEndsItAtOnce() {
        MouseYield y = new MouseYield();
        y.flick();
        y.clear();
        assertFalse(y.pending());
        assertFalse(y.rests());
    }
}
