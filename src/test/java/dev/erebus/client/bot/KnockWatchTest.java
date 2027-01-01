package dev.erebus.client.bot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: how long a hit of ours can't be seen on them. Both pings are 2 ticks, and we hit on tick 100. */
class KnockWatchTest {
    private final KnockWatch watch = new KnockWatch();

    private boolean unseen(int tick, boolean onGround) {
        return watch.unseen(100, tick, onGround, 4);
    }

    @Test
    void untilTheyLeaveTheGround() {
        for (int tick = 101; tick <= 105; tick++) assertTrue(unseen(tick, true));
        assertFalse(unseen(106, false));
        assertFalse(unseen(107, true), "and down again is no other hit");
    }

    @Test
    void someoneInTheAirAlreadyShowsNothing() {
        for (int tick = 101; tick <= 103; tick++) assertTrue(unseen(tick, false));
    }

    @Test
    void aHitThatNeverShowsDidNothing() {
        for (int tick = 101; tick <= 107; tick++) assertTrue(unseen(tick, true));
        assertFalse(unseen(108, true));
    }

    @Test
    void theNextHitStartsOver() {
        unseen(101, true);
        assertFalse(unseen(102, false));
        assertTrue(watch.unseen(110, 111, true, 4));
    }

    @Test
    void aClockThatStartsOverIsNoHit() {
        assertFalse(unseen(3, true)); // a new body after a death
    }

    /** As measured on the arena's server: the first move with it comes their ping and a tick after it counted. */
    @Test
    void whenTheFirstMoveWithItIs() {
        // thrown 6 ticks after the hit with our ping as the lead, they have made four moves on the pearl's first tick
        int lead = 2;
        assertEquals(4, lead + 1 - KnockWatch.firstMove(100, 106, 4) + 1);
    }
}
