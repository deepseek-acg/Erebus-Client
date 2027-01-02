package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which hits a hurt window swallows, over a run of them. Windows are 10 ticks long and the ping is 2 unless said. */
class HitWindowTest {
    private static final int THEM = 7;
    private final HitWindow window = new HitWindow();

    /** A hit at {@code now} on someone whose hurt animation has {@code hurtTime} ticks left. */
    private boolean swallowed(int now, int hurtTime, float charge, boolean byOpponent, int ping) {
        return window.note(now, THEM, 10, hurtTime, charge, byOpponent, ping);
    }

    @Test
    void theFirstHitCounts() {
        assertFalse(swallowed(100, 0, 1, false, 2));
    }

    @Test
    void aSecondHitInTheSameWindowIsSwallowed() {
        swallowed(100, 0, 1, false, 2);
        assertTrue(swallowed(102, 0, 1, false, 2));  // the window is still on its way to you
        assertTrue(swallowed(105, 7, 1, true, 2));
        assertFalse(swallowed(111, 1, 1, true, 2));  // over by the time this one gets there
    }

    @Test
    void fastClicksCountOnceAWindow() {
        assertFalse(swallowed(100, 0, 0.2f, false, 2)); // a weak hit on someone not hurt still lands
        assertTrue(swallowed(103, 9, 0.3f, true, 2));   // the next ones do next to nothing on top of it
        assertTrue(swallowed(106, 6, 0.4f, true, 2));
        assertFalse(swallowed(108, 4, 1, true, 2));     // a full one does
        assertTrue(swallowed(109, 3, 1, true, 2));      // and nothing on top of that
    }

    @Test
    void someoneElsesHitSwallowsYoursButFireDoesNot() {
        assertTrue(swallowed(100, 7, 1, true, 2));
        assertFalse(new HitWindow().note(100, THEM, 10, 7, 1, false, 2));
    }

    @Test
    void anotherOpponentHasTheirOwnWindow() {
        swallowed(100, 0, 1, false, 2);
        assertFalse(window.note(102, THEM + 1, 10, 0, 1, false, 2));
    }

    @Test
    void aNewLifeStartsOver() {
        swallowed(5000, 0, 1, false, 2);
        assertFalse(swallowed(10, 0, 1, false, 2)); // ticks count from 0 again
    }
}
