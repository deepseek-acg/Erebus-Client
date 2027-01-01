package dev.erebus.client.bot;

import dev.erebus.client.bot.TossTurn.Act;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when a pearl leaves the hand, and when the bot stops trying. */
class TossTurnTest {
    private int tick = 100;
    private final TossTurn turn = new TossTurn(() -> tick);

    /** One tick of a throw at pitch 30 with the hands ours and no screen. */
    private Act next(boolean pearlInHand, double yawOff, double pitchOff) {
        return turn.next(pearlInHand, yawOff, pitchOff, 30, true, false);
    }

    /** One tick of a steep throw far to the side, from a view with this pitch. */
    private Act steep(float pitch, float view) {
        return turn.next(true, 120, pitch - view, pitch, true, false);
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
    void straightDownAnyYawWill() {
        turn.begin();
        assertEquals(Act.THROW, steep(90, 90));
        assertEquals(Act.THROW, steep(79, 79));
        assertEquals(Act.WAIT, steep(78, 78));
    }

    @Test
    void straightDownThePitchStillCounts() {
        turn.begin();
        assertEquals(Act.THROW, steep(90, 86.1f));
        assertEquals(Act.THROW, steep(79, 75.1f));
        assertEquals(Act.WAIT, steep(90, 86));
        assertEquals(Act.WAIT, steep(79, 83));
        assertEquals(Act.WAIT, steep(30, 85), "looking down says nothing about a throw that isn't");
    }

    @Test
    void straightDownKeepsTheYaw() {
        assertEquals(-60, TossTurn.yaw(120, 79, -60));
        assertEquals(120, TossTurn.yaw(120, 78, -60));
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
        assertEquals(Act.GIVE_UP, turn.next(true, 0, 0, 30, false, false));
    }

    @Test
    void aScreenGivesUp() {
        turn.begin();
        assertEquals(Act.GIVE_UP, turn.next(true, 0, 0, 30, true, true));
    }

    @Test
    void restsFiveTicksAfterGivingUp() {
        turn.begin();
        turn.next(true, 0, 0, 30, false, false);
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
