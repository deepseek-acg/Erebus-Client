package dev.erebus.client.module.movement.antivoid;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Pins when a pearl throw counts as cancelled by the server, from the counts and pearls the client sees after it. */
class ThrowReceiptTest {
    /** The first tick on which the throw counts as cancelled, or -1: 16 pearls before it, an answer due in 6 ticks. */
    private static int cancelledOn(int[] counts, int seenFrom) {
        ThrowReceipt r = new ThrowReceipt();
        r.clicked(16, 6);
        int on = -1;
        for (int t = 1; t <= 200; t++) {
            int count = counts[Math.min(t, counts.length) - 1];
            if (!r.cancelled(count, t >= seenFrom)) continue;
            assertEquals(-1, on, "told twice");
            on = t;
        }
        return on;
    }

    private static final int NEVER = 1000;

    @Test
    void theCountComesBackWithNoPearlInTheAir() {
        assertEquals(4, cancelledOn(new int[]{15, 15, 15, 16}, NEVER));
        assertEquals(1 + 20, cancelledOn(counts(20, 15, 16), NEVER)); // however slow the connection is
    }

    @Test
    void aPearlInTheAirIsATakenThrow() {
        assertEquals(-1, cancelledOn(new int[]{15, 15, 15, 16}, 3)); // the count is up again as you picked one up
        assertEquals(-1, cancelledOn(new int[]{16}, 5));
    }

    @Test
    void aCountThatStaysDownIsATakenThrow() {
        assertEquals(-1, cancelledOn(new int[]{15}, NEVER)); // one that landed before it was seen
        assertEquals(-1, cancelledOn(counts(100, 15, 16), NEVER)); // bought long after it
    }

    @Test
    void aClickDuringTheCooldownShownIsJudgedByTheServersAnswerAlone() {
        // the game doesn't take the pearl off the stack then, the server does if it takes the click
        assertEquals(7, cancelledOn(new int[]{16}, NEVER));
        assertEquals(-1, cancelledOn(new int[]{16, 16, 16, 15}, NEVER));
    }

    @Test
    void nothingIsCancelledWithoutAThrow() {
        ThrowReceipt r = new ThrowReceipt();
        assertEquals(false, r.cancelled(16, false));
        r.clicked(16, 0);
        r.clear();
        assertEquals(false, r.cancelled(16, false));
    }

    private static int[] counts(int ticks, int first, int then) {
        int[] out = new int[ticks + 1];
        java.util.Arrays.fill(out, first);
        out[ticks] = then;
        return out;
    }
}
