package dev.erebus.client.bot;

import dev.erebus.client.bot.TossTurn.Act;
import org.junit.jupiter.api.Test;

import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when a pearl leaves the hand, and when the bot stops trying. */
class TossTurnTest {
    private int tick = 100;
    private final TossTurn turn = new TossTurn(() -> tick);

    /** One tick of a throw with the hands ours and no screen. */
    private Act next(boolean pearlInHand, double yawOff, double pitchOff) {
        return turn.next(pearlInHand, yawOff, pitchOff, () -> true, true, false);
    }

    @Test
    void throwsWhenOnIt() {
        assertTrue(turn.begin());
        assertEquals(Act.THROW, next(true, 4.9, 3.9));
        assertEquals(Act.THROW, next(true, -4.9, -3.9));
    }

    @Test
    void waitsForTheHand() {
        turn.begin();
        assertEquals(Act.WAIT, next(false, 0, 0));
        assertEquals(Act.THROW, next(true, 0, 0));
    }

    @Test
    void waitsForTheView() {
        turn.begin();
        assertEquals(Act.WAIT, next(true, 5, 0));
        assertEquals(Act.WAIT, next(true, -5, 0));
        assertEquals(Act.WAIT, next(true, 0, 4));
        assertEquals(Act.WAIT, next(true, 0, -4));
    }

    @Test
    void waitsForAViewThatLandsRight() {
        turn.begin();
        for (int i = 1; i <= 8; i++) assertEquals(Act.WAIT, turn.next(true, 1, 1, () -> false, true, false));
        assertEquals(Act.THROW, next(true, 1, 1));
        turn.begin();
        for (int i = 1; i <= 8; i++) turn.next(true, 1, 1, () -> false, true, false);
        assertEquals(Act.GIVE_UP, turn.next(true, 1, 1, () -> false, true, false));
    }

    @Test
    void theLandingIsOnlyWorkedOutForAClickThatCouldGoOut() {
        turn.begin();
        BooleanSupplier never = () -> {
            throw new AssertionError("no click could go out");
        };
        assertEquals(Act.WAIT, turn.next(false, 0, 0, never, true, false));
        assertEquals(Act.WAIT, turn.next(true, 5, 0, never, true, false));
        assertEquals(Act.GIVE_UP, turn.next(true, 0, 0, never, false, false));
    }

    @Test
    void givesUpAfterNineTicks() {
        turn.begin();
        for (int i = 1; i <= 8; i++) assertEquals(Act.WAIT, next(true, 20, 0), "tick " + i);
        assertEquals(Act.GIVE_UP, next(true, 20, 0));
    }

    @Test
    void theNinthTickCanStillThrow() {
        turn.begin();
        for (int i = 1; i <= 8; i++) next(true, 20, 0);
        assertEquals(Act.THROW, next(true, 0, 0));
    }

    @Test
    void everyThrowHasItsOwnNineTicks() {
        turn.begin();
        for (int i = 1; i <= 8; i++) next(true, 20, 0);
        next(true, 0, 0);
        assertTrue(turn.begin());
        assertEquals(Act.WAIT, next(true, 20, 0));
    }

    @Test
    void lostHandsGiveUp() {
        turn.begin();
        assertEquals(Act.GIVE_UP, turn.next(true, 0, 0, () -> true, false, false));
    }

    @Test
    void aScreenGivesUp() {
        turn.begin();
        assertEquals(Act.GIVE_UP, turn.next(true, 0, 0, () -> true, true, true));
    }

    @Test
    void restsFiveTicksAfterGivingUp() {
        turn.begin();
        turn.next(true, 0, 0, () -> true, false, false);
        for (int i = 0; i <= 5; i++, tick++) assertFalse(turn.begin(), i + " ticks after");
        assertTrue(turn.begin());
    }

    @Test
    void aThrowThatIsNoLongerGoodRestsToo() {
        turn.begin();
        turn.giveUp();
        assertFalse(turn.begin());
        tick += 6;
        assertTrue(turn.begin());
    }

    @Test
    void aClockThatStartsOverEndsTheRest() {
        turn.begin();
        turn.giveUp();
        tick = 0; // a new body after a death
        assertTrue(turn.begin());
    }
}
