package dev.erebus.client.bot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: whose turn it is with the walking keys. */
class WalkTurnTest {
    private final WalkTurn turn = new WalkTurn();

    /** Somebody else has the keys on every tick from the first to the last, and the Feet have them right after. */
    private void offFrom(int first, int last) {
        for (int tick = first; tick <= last; tick++) assertFalse(turn.ours(tick), "tick " + tick);
        assertTrue(turn.ours(last + 1));
    }

    @Test
    void oursAtFirst() {
        assertTrue(turn.ours(0));
        assertTrue(turn.ours(1));
    }

    @Test
    void aForeignPressKeepsUsOffForSixTicks() {
        assertEquals(6, WalkTurn.KEEP_OFF);
        turn.pressed(10, false, false);
        offFrom(10, 15);
    }

    @Test
    void anotherPressStartsOver() {
        turn.pressed(10, false, false);
        turn.pressed(13, false, false);
        offFrom(13, 18);
    }

    @Test
    void ourOwnPressDoesNot() {
        turn.pressed(10, true, false);
        assertTrue(turn.ours(10));
        turn.pressed(10, false, false);
        turn.pressed(13, true, false);
        offFrom(13, 15);
    }

    @Test
    void aScreenLettingGoOfEverythingDoesNot() {
        turn.pressed(10, false, true);
        assertTrue(turn.ours(10));
        turn.pressed(10, false, false);
        turn.pressed(13, false, true);
        offFrom(13, 15);
    }
}
