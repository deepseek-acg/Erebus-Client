package dev.erebus.arena;

import dev.erebus.arena.MatchFlow.Event;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MatchFlowTest {
    private static final int LIMIT = 100;
    private final MatchFlow flow = new MatchFlow(LIMIT);

    private Event both() {
        return flow.tick(true, true, false, false);
    }

    /** Runs up to and including the start of a fight. */
    private void start() {
        assertEquals(Event.RESET, both());
        for (int i = 1; i < 60; i++) assertEquals(Event.NONE, both(), "countdown tick " + i);
        assertEquals(Event.START, both());
    }

    @Test
    void waitsForBothThenCountsDown() {
        assertEquals(Event.NONE, flow.tick(true, false, false, false));
        assertEquals(Event.NONE, flow.tick(true, true, true, false)); // still on the death screen
        start();
        assertEquals(0, flow.fightTicks());
    }

    @Test
    void aDeathEndsIt() {
        start();
        both();
        assertEquals(Event.SECOND_WINS, flow.tick(true, true, true, false));
        assertEquals(2, flow.fightTicks());
        assertEquals(Event.NONE, flow.tick(true, true, true, false));
        start();
        assertEquals(Event.FIRST_WINS, flow.tick(true, true, false, true));
    }

    @Test
    void bothDeadInOneTickIsADraw() {
        start();
        assertEquals(Event.BOTH_DEAD, flow.tick(true, true, true, true));
    }

    @Test
    void theLimitEndsIt() {
        start();
        for (int i = 1; i < LIMIT; i++) assertEquals(Event.NONE, both());
        assertEquals(Event.TIME, both());
        assertEquals(LIMIT, flow.fightTicks());
    }

    @Test
    void aDeathOnTheLastTickStillCounts() {
        start();
        for (int i = 1; i < LIMIT; i++) both();
        assertEquals(Event.FIRST_WINS, flow.tick(true, true, false, true));
    }

    @Test
    void leavingVoidsTheMatch() {
        start();
        assertEquals(Event.VOID, flow.tick(true, false, false, false));
        assertEquals(Event.NONE, flow.tick(true, false, false, false));
        start();
    }

    @Test
    void leavingInTheCountdownVoidsItToo() {
        assertEquals(Event.RESET, both());
        assertEquals(Event.VOID, flow.tick(false, true, false, false));
    }

    @Test
    void threeVoidsInARowGiveUp() {
        for (int i = 0; i < 2; i++) {
            start();
            assertEquals(Event.VOID, flow.tick(true, false, false, false));
        }
        start();
        assertEquals(Event.GIVE_UP, flow.tick(true, false, false, false));
    }

    @Test
    void aFinishedMatchClearsTheVoidCount() {
        for (int i = 0; i < 4; i++) {
            start();
            assertEquals(Event.VOID, flow.tick(true, false, false, false));
            start();
            assertEquals(Event.FIRST_WINS, flow.tick(true, true, false, true));
        }
    }

    @Test
    void someoneWhoStaysAwayGivesUp() {
        start();
        assertEquals(Event.VOID, flow.tick(true, false, false, false));
        for (int i = 1; i < 600; i++) assertEquals(Event.NONE, flow.tick(true, false, false, false));
        assertEquals(Event.GIVE_UP, flow.tick(true, false, false, false));
    }

    @Test
    void theFirstJoinMayTakeAsLongAsItNeeds() {
        for (int i = 0; i < 5000; i++) assertEquals(Event.NONE, flow.tick(true, false, false, false));
        start();
    }

    @Test
    void noDeathCountsBeforeTheStart() {
        assertEquals(Event.RESET, both());
        assertEquals(Event.VOID, flow.tick(true, true, true, false)); // died in the countdown: play it again
    }
}
