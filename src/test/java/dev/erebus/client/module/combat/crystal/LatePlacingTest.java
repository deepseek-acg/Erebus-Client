package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: how long the next crystal waits for a moving opponent's hurt time. */
class LatePlacingTest {
    @Test
    void placedInTimeForTheBreak() {
        // hurt until 110, answered in 3 ticks and broken a tick later: down at 105 with one to spare
        assertEquals(5, LatePlacing.wait(100, 110, 3, 1));
        assertEquals(0, LatePlacing.wait(105, 110, 3, 1));
        assertEquals(0, LatePlacing.wait(108, 110, 3, 1));
    }

    @Test
    void noWaitWithoutHurtTime() {
        assertEquals(0, LatePlacing.wait(100, Integer.MIN_VALUE, 3, 1));
        assertEquals(0, LatePlacing.wait(100, 100, 1, 0));
    }

    @Test
    void highPingDoesNotWait() {
        assertEquals(0, LatePlacing.wait(100, 110, 10, 0));
    }

    @Test
    void anUnbelievableHurtTimeIsIgnored() {
        assertEquals(0, LatePlacing.wait(100, 100 + 2 * LatePlacing.HURT_TICKS + 1, 1, 0));
    }

    @Test
    void onlySomeoneOnTheMove() {
        assertFalse(LatePlacing.moving(0));
        assertFalse(LatePlacing.moving(0.05));
        assertTrue(LatePlacing.moving(0.2));
    }
}
