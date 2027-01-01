package dev.erebus.client.bot;

import dev.erebus.client.bot.Look.Act;
import dev.erebus.client.bot.Look.Camera;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: when the bot turns the camera to the opponent, and when it leaves it to somebody else. */
class LookTest {
    /** Nobody uses the camera. */
    private static final Camera FREE = new Camera(false, false, false, false, false);
    /** Only our own turn runs. */
    private static final Camera OURS = new Camera(false, false, false, true, true);
    /** Somebody else's turn runs, without having taken the hands. */
    private static final Camera THEIRS = new Camera(false, false, false, true, false);

    private static final Camera[] TAKEN_MID_TURN = {new Camera(true, false, false, true, true),
            new Camera(false, true, false, true, true), new Camera(false, false, true, true, true)};

    @Test
    void turnsOnlyOnceTheyAreFarToTheSide() {
        assertEquals(Act.NOTHING, Look.decide(false, FREE, 59));
        assertEquals(Act.TURN, Look.decide(false, FREE, 61));
        assertEquals(Act.TURN, Look.decide(false, FREE, 180));
    }

    @Test
    void goesOnUntilTheyAreNearTheMiddle() {
        assertEquals(Act.TURN, Look.decide(true, OURS, 59));
        assertEquals(Act.TURN, Look.decide(true, OURS, 16));
        assertEquals(Act.STOP, Look.decide(true, OURS, 14));
    }

    @Test
    void stopsItsTurnForTheHandsAScreenOrThePlayersMouse() {
        for (Camera taken : TAKEN_MID_TURN) assertEquals(Act.STOP, Look.decide(true, taken, 120), taken.toString());
    }

    @Test
    void doesNotStartWhileTheCameraIsNeeded() {
        for (Camera taken : TAKEN_MID_TURN) {
            Camera still = new Camera(taken.handsTaken(), taken.screenOpen(), taken.mouseMoving(), false, false);
            assertEquals(Act.NOTHING, Look.decide(false, still, 120), still.toString());
        }
    }

    @Test
    void neverTouchesSomebodyElsesTurn() {
        for (boolean going : new boolean[]{false, true}) {
            assertEquals(Act.NOTHING, Look.decide(going, THEIRS, 120));
            assertEquals(Act.NOTHING, Look.decide(going, THEIRS, 5));
            assertEquals(Act.NOTHING, Look.decide(going, THEIRS, Double.NaN));
            assertEquals(Act.NOTHING, Look.decide(going, new Camera(true, false, false, true, false), 120));
        }
    }

    @Test
    void asksAgainWhenSomebodyEndedItsTurnHalfway() {
        assertEquals(Act.TURN, Look.decide(true, FREE, 30));
        assertEquals(Act.NOTHING, Look.decide(true, FREE, 14));
    }

    @Test
    void withNobodyInSightItDoesNothingButStopItsOwnTurn() {
        assertEquals(Act.NOTHING, Look.decide(false, FREE, Double.NaN));
        assertEquals(Act.STOP, Look.decide(true, OURS, Double.NaN));
    }
}
