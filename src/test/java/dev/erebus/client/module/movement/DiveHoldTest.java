package dev.erebus.client.module.movement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiveHoldTest {
    /** Ticks of a hold left, running {@code ticks} ticks of a quiet aim with no click. */
    private static DiveHold.Hold quiet(DiveHold.Hold h, int ticks) {
        for (int i = 0; i < ticks; i++) h = DiveHold.next(h, true, true, false, false, true);
        return h;
    }

    @Test
    void clickOnSomeoneHoldsForItsMemory() {
        DiveHold.Hold h = DiveHold.next(DiveHold.Hold.NONE, true, true, true, true, true);
        assertTrue(DiveHold.attacking(h, false, true));
        // no weapon and no aim from here on, so only the click's own memory can hold the clutch off
        for (int i = 0; i < DiveHold.HIT_MEMORY - 1; i++) h = DiveHold.next(h, true, false, false, false, false);
        assertTrue(DiveHold.attacking(h, false, true), "still held one tick before the memory runs out");
        h = DiveHold.next(h, true, false, false, false, false);
        assertEquals(0, h.hit());
        assertFalse(DiveHold.attacking(h, false, true));
    }

    @Test
    void aClickInTheAimKeepsALongDiveThePlayers() {
        DiveHold.Hold h = DiveHold.next(DiveHold.Hold.NONE, true, true, false, false, true);
        h = quiet(h, 10);
        assertEquals(DiveHold.ATTEMPT_MEMORY - 10, h.attempt());
        // a click on them, still aimed: another whole stretch, so a dive longer than the memory stays the player's
        h = DiveHold.next(h, true, true, true, true, true);
        assertEquals(DiveHold.ATTEMPT_MEMORY, h.attempt());
        h = quiet(h, DiveHold.ATTEMPT_MEMORY - 1);
        assertTrue(DiveHold.attacking(h, false, true));
    }

    @Test
    void aMissGivesTheFallBackAtOnce() {
        DiveHold.Hold h = DiveHold.next(DiveHold.Hold.NONE, true, true, true, true, true);
        assertTrue(DiveHold.attacking(h, false, true));
        // the next swing has nothing under the crosshair: the dive is over, and the clutch may come even mid-aim
        h = DiveHold.next(h, true, true, true, false, true);
        assertTrue(h.missed());
        assertFalse(DiveHold.attacking(h, false, true));
    }

    @Test
    void theKeyHeldOnSomeoneIsANewAttemptAfterAMiss() {
        DiveHold.Hold h = DiveHold.next(DiveHold.Hold.NONE, true, true, true, false, true);
        assertTrue(h.missed());
        assertFalse(DiveHold.attacking(h, false, true));
        // no click, but the key is down and someone is in the aim: that is the player attacking again
        assertTrue(DiveHold.attacking(h, true, true));
        // looking off them (the clutch's own turn, say) is not an attempt
        assertFalse(DiveHold.attacking(h, true, false));
    }

    @Test
    void aWeaponHeldOnSomeoneHoldsForATimeThenLetsGo() {
        DiveHold.Hold h = DiveHold.next(DiveHold.Hold.NONE, true, true, false, false, true);
        assertTrue(DiveHold.attacking(h, false, true));
        h = quiet(h, DiveHold.ATTEMPT_MEMORY - 1);
        assertTrue(DiveHold.attacking(h, false, true));
        h = quiet(h, 1);
        assertFalse(DiveHold.attacking(h, false, true), "an aim with no click is not an attack for ever");
        // looking off them and back is a fresh attempt, with the whole time again
        h = DiveHold.next(h, true, false, false, false, true);
        h = DiveHold.next(h, true, true, false, false, true);
        assertEquals(DiveHold.ATTEMPT_MEMORY, h.attempt());
    }

    @Test
    void aWeaponWithNobodyInTheAimHoldsNothing() {
        DiveHold.Hold h = DiveHold.next(DiveHold.Hold.NONE, true, false, false, false, true);
        assertEquals(-1, h.attempt());
        assertFalse(DiveHold.attacking(h, false, false));
        // a sword (or nothing) in hand is no dive whatever is in the aim
        h = DiveHold.next(DiveHold.Hold.NONE, true, true, false, false, false);
        assertFalse(DiveHold.attacking(h, false, true));
    }

    @Test
    void theGroundClearsEverything() {
        DiveHold.Hold h = DiveHold.next(DiveHold.Hold.NONE, true, true, true, false, true);
        assertTrue(h.missed());
        h = DiveHold.next(h, false, true, false, false, true);
        assertEquals(DiveHold.Hold.NONE, h);
    }

    @Test
    void someoneBelowIsInReachAsFarAsTheFallCanBeSteered() {
        assertTrue(DiveHold.within(2.9, 1), "right under the fall");
        assertFalse(DiveHold.within(4, 5), "no time left to get over there");
        assertTrue(DiveHold.within(6, 25), "a long fall can be steered over");
        assertFalse(DiveHold.within(20, 40), "too far for any fall seen here");
        assertFalse(DiveHold.within(0, 0), "already level with them");
        assertTrue(DiveHold.steer(20) > DiveHold.steer(10));
    }

    @Test
    void aCatchWaitsOnlyWhileItsTurnStillFits() {
        assertEquals(5, DiveHold.spare(12, 4));
        assertEquals(0, DiveHold.spare(4 + DiveHold.CLICK_SPARE, 4), "the last tick there is");
        assertEquals(0, DiveHold.spare(2, 4), "late already: now");
    }

    @Test
    void aFastDiveWithTheWeaponOutIsSeenFromFurtherUp() {
        assertEquals(10, DiveHold.look(3, false));
        assertEquals(10, DiveHold.look(0.3, true));
        assertTrue(DiveHold.look(3, true) >= 40);
    }
}
