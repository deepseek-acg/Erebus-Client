package dev.erebus.client.module.combat.legacy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the hurt window your own hits opened, counted from the click. */
class HitClockTest {
    private static final double PING = 3; // an answer takes about three ticks

    @Test
    void theNextHitCountsTenTicksAfterTheOneThatLanded() {
        HitClock c = new HitClock();
        assertEquals(0, c.ticksToOpen(100, PING));
        c.hit(100, false, PING);
        assertEquals(10, c.ticksToOpen(100, PING));
        assertEquals(3, c.hurt(103, PING));
        assertEquals(1, c.ticksToOpen(109, PING));
        assertEquals(0, c.ticksToOpen(110, PING)); // whatever the hurt animation still shows
    }

    @Test
    void aHitThatNeverLandedOpensNothing() {
        HitClock c = new HitClock();
        c.hit(100, false, PING);
        assertTrue(c.ticksToOpen(105, PING) > 0);  // the answer may still be on its way
        assertEquals(0, c.ticksToOpen(106, PING)); // it isn't: hit again
        c.hit(106, false, PING);
        assertEquals(10, c.ticksToOpen(106, PING));
    }

    @Test
    void theLaterOfTwoHitsIsTheOneWhenItFitsTheAnswer() {
        HitClock c = new HitClock();
        c.hit(100, false, PING); // a moment too early
        c.hit(102, false, PING); // the spare one
        assertEquals(-1, c.hurt(105, PING)); // teaches nothing about the delay
        assertEquals(0, c.ticksToOpen(112, PING));
        assertEquals(1, c.ticksToOpen(111, PING));
    }

    @Test
    void theFirstOfTwoHitsStaysTheOneWhenItFits() {
        HitClock c = new HitClock();
        c.hit(100, false, PING);
        c.hit(102, false, PING);
        c.hurt(103, PING);
        assertEquals(0, c.ticksToOpen(110, PING));
    }

    @Test
    void remembersACritInTheWindow() {
        HitClock c = new HitClock();
        c.hit(100, false, PING);
        c.hurt(103, PING);
        assertFalse(c.crit());
        c.hit(105, true, PING); // lands the difference, and keeps the window's clock
        assertTrue(c.crit());
        assertEquals(0, c.ticksToOpen(110, PING));
        c.hit(110, false, PING);
        assertFalse(c.crit());
    }

    @Test
    void hurtBySomethingElseIsNotYours() {
        HitClock c = new HitClock();
        assertEquals(-1, c.hurt(90, PING));
        c.hit(100, false, PING);
        assertEquals(-1, c.hurt(100, PING)); // before the hit could be there
        assertEquals(0, c.ticksToOpen(106, PING));
    }
}
