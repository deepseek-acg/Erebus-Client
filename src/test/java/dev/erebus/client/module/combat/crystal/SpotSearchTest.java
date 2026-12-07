package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The wait rule for a spot the opponent's own body blocks: the next ticks only, in order, and never past the horizon.
 * A target standing on the base must come back as "no wait" on the spot's first blocked tick, so another base is worked
 * instead of the aura aiming at one that cannot be clicked.
 */
class SpotSearchTest {
    @Test
    void asksOnlyFutureTicksInOrder() {
        AtomicInteger asked = new AtomicInteger();
        assertFalse(SpotSearch.clearsWithin(3, k -> {
            assertEquals(asked.incrementAndGet(), k, "ticks are asked in order, starting at the next one");
            return false;
        }));
        assertEquals(3, asked.get(), "every tick of the horizon is asked when none fits");
    }

    @Test
    void stopsAtTheFirstFittingTick() {
        AtomicInteger asked = new AtomicInteger();
        assertTrue(SpotSearch.clearsWithin(4, k -> {
            asked.incrementAndGet();
            return k == 2;
        }));
        assertEquals(2, asked.get(), "no tick past the fitting one is asked");
    }

    @Test
    void aZeroHorizonNeverWaits() {
        AtomicInteger asked = new AtomicInteger();
        assertFalse(SpotSearch.clearsWithin(0, k -> {
            asked.incrementAndGet();
            return true;
        }));
        assertEquals(0, asked.get());
    }

    @Test
    void aWalkingWaitIsShorterThanALiftOne() {
        assertTrue(SpotSearch.WALK_CLEAR_WAIT > 0, "a target whose walk clears the cell is worth a tick or two");
        assertTrue(SpotSearch.WALK_CLEAR_WAIT < SpotSearch.MAX_CLEAR_WAIT, "a lift is waited for longer than a walk");
    }

    @Test
    void aWalkWaitCoversTheTurnToTheSpot() {
        assertEquals(SpotSearch.WALK_CLEAR_WAIT, SpotSearch.clearHorizon(false, 0, 0), "a click due now: the short floor");
        assertEquals(SpotSearch.WALK_CLEAR_WAIT, SpotSearch.clearHorizon(false, -3, 0), "a click already overdue: the short floor");
        assertEquals(5, SpotSearch.clearHorizon(false, 5, 0), "a turn of five ticks is held through, not dropped before its click");
        assertEquals(SpotSearch.MAX_CLEAR_WAIT, SpotSearch.clearHorizon(false, 40, 0), "never longer than the long wait");
        assertEquals(SpotSearch.MAX_CLEAR_WAIT + 2, SpotSearch.clearHorizon(true, 0, 0), "a lift has its own, longer one");
    }

    @Test
    void aWalkWaitAlsoCoversTheServersLag() {
        assertEquals(7, SpotSearch.clearHorizon(false, 5, 2), "the gate counts the body's boxes two ticks either side");
        assertEquals(5, SpotSearch.clearHorizon(false, 5, -1), "a nonsense lag never shortens the turn");
        assertEquals(SpotSearch.MAX_CLEAR_WAIT, SpotSearch.clearHorizon(false, 40, 3), "the smear can't pass the long wait");
        assertEquals(SpotSearch.MAX_CLEAR_WAIT + 2, SpotSearch.clearHorizon(true, 0, 3), "a lift's wait is the same with any lag");
    }
}
