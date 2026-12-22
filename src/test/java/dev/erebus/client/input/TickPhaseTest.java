package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How a shift is spread over frames, and how much of the tab list's ping is believed. */
class TickPhaseTest {
    @Test
    void aFrameGivesUpAFifthOfItsTimeAtMost() {
        assertEquals(1.4, TickPhase.share(25, 7), 1e-9);
        assertEquals(0.5, TickPhase.share(0.5, 7), 1e-9);
        assertEquals(0, TickPhase.share(0, 7));
        assertEquals(0, TickPhase.share(25, 0));
        assertEquals(0, TickPhase.share(25, -3));
    }

    @Test
    void aShiftIsUsedUpExactly() {
        double pending = 25;
        double held = 0;
        for (int i = 0; i < 100; i++) {
            double take = TickPhase.share(pending, 7);
            pending -= take;
            held += take;
        }
        assertEquals(25, held, 1e-9);
        assertEquals(0, pending);
    }

    @Test
    void theTabListsZeroIsNoPingUntilItHasBeenMeasured() {
        assertEquals(Double.POSITIVE_INFINITY, TickPhase.pingBound(0, 10, true));
        assertEquals(Double.POSITIVE_INFINITY, TickPhase.pingBound(0, 44, true));
        assertTrue(TickPhase.pingBound(0, 45, true) <= 5);
        // tab plugins show 0 for everyone: only a server in the local network can really be that close
        assertEquals(Double.POSITIVE_INFINITY, TickPhase.pingBound(0, 600, false));
    }

    /** The server's own average starts at 0 and takes a quarter of each new measure, so it climbs for a minute. */
    @Test
    void aPingStillClimbingIsNeverReadTooLow() {
        for (int real = 0; real <= 400; real++) {
            int shown = 0;
            for (int measures = 1; measures < 40; measures++) {
                shown = (shown * 3 + real) / 4;
                // the tab list is sent every 30 s, so it shows this many measures at the latest 30 s after the last
                double bound = TickPhase.pingBound(shown, 30 + 15 * measures, false);
                assertTrue(bound >= real, real + " ms shown as " + shown + " after " + measures + ": " + bound);
                assertTrue(TickPhase.pingBound(shown, 16, false) >= real);
            }
            if (real >= 4) assertTrue(TickPhase.pingBound(shown, 900, false) <= real + 4);
        }
    }
}
