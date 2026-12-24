package dev.erebus.client.module.movement;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YawStepsTest {
    private static final double COUNT = 0.15;

    /** The counts a tick's turn gets, sent as they come out. */
    private static int turn(YawSteps s, double step) {
        int more = s.counts(step, COUNT);
        s.sent(step + more * COUNT);
        return more;
    }

    /** Two blocks after a turn by the same number of mouse counts are what Grim calls DuplicateRotPlace. */
    @Test
    void theSameTurnBeforeTwoBlocksIsMadeAnother() {
        YawSteps s = new YawSteps();
        assertEquals(0, turn(s, 12.6));
        s.placed();
        assertEquals(1, turn(s, 12.6));
        s.placed();
        turn(s, 5);
        turn(s, 6);
        s.placed();
        assertEquals(2, turn(s, 12.6)); // the turn after a block is one the block before it may be checked with
        assertEquals(0, turn(s, 12.6)); // from there on only the last block is compared
    }

    /** A block that comes in before its tick's movement is checked with the turn before it, so that one counts too. */
    @Test
    void theTurnBeforeTheLastBlocksOneCountsToo() {
        YawSteps s = new YawSteps();
        turn(s, 9);
        turn(s, 9.15);
        s.placed();
        assertEquals(1, turn(s, 9.15));
        assertEquals(3, turn(s, 9)); // 9, 9.15 and the 9.3 after the block are all taken
    }

    /** Small turns are not looked at, and a tick without one leaves the last as it was. */
    @Test
    void smallTurnsAreLeftAlone() {
        YawSteps s = new YawSteps();
        turn(s, 1.5);
        s.placed();
        assertEquals(0, turn(s, 1.5));
        turn(s, 30);
        turn(s, 0);
        s.placed();
        assertNotEquals(0, turn(s, 30));
    }

    /** At the lowest sensitivity a count is under the margin: it takes more of them. */
    @Test
    void aTinyCountTakesMoreOfThem() {
        YawSteps s = new YawSteps();
        s.sent(20);
        s.placed();
        int more = s.counts(20, 0.004);
        assertTrue(more * 0.004 > YawSteps.APART, "counts " + more);
    }

    @Test
    void aSmallCorrectionStaysOnItsSideOfTheSeam() {
        assertEquals(179.7, YawSteps.offSeam(-179.5, 179), 1e-9, "a little past it from the one side");
        assertEquals(-179.7, YawSteps.offSeam(179.5, -178), 1e-9, "and from the other");
        assertEquals(179.7, YawSteps.offSeam(180, 90), 1e-9, "never right on it");
        assertEquals(-179.7, YawSteps.offSeam(-180, -90), 1e-9);
        assertEquals(179.7, YawSteps.offSeam(180, 0), 1e-9);
    }

    @Test
    void anyOtherYawIsLeftAsItIs() {
        assertEquals(-170, YawSteps.offSeam(-170, 170), 1e-9, "a real turn over it");
        assertEquals(179, YawSteps.offSeam(179, 170), 1e-9);
        assertEquals(45, YawSteps.offSeam(45, 0), 1e-9);
        assertEquals(-538.5, YawSteps.offSeam(-538.5, 170), 1e-9, "given back as it came");
    }

    /** From a real run: the first block came in late, was checked with the turn after it, and the next turned alike. */
    @Test
    void theTurnAfterABlockCountsAsItsOwnToo() {
        YawSteps s = new YawSteps();
        turn(s, 6.3);
        turn(s, 4.8);
        s.placed();
        turn(s, 0); // nothing turned on this one: still waiting for the next turn
        assertEquals(0, turn(s, 6.75));
        turn(s, 20);
        assertEquals(1, turn(s, 6.75));
    }

    /**
     * Grim's own rule over random bridging: however early or late each block comes in, by a turn, it is never checked
     * with a turn as large as the one kept from the block before.
     */
    @Test
    void noTwoBlocksAreCheckedWithTheSameTurn() {
        Random random = new Random(7);
        for (int run = 0; run < 300; run++) {
            YawSteps s = new YawSteps();
            List<Double> turns = new ArrayList<>();
            List<Integer> blocks = new ArrayList<>(); // the turn each block went in on
            for (int tick = 0; tick < 120; tick++) {
                if (random.nextInt(3) > 0) { // few sizes, so that they often come out alike
                    double step = COUNT * (14 + random.nextInt(4));
                    step += s.counts(step, COUNT) * COUNT;
                    s.sent(step);
                    turns.add(step);
                }
                if (!turns.isEmpty() && random.nextInt(4) == 0) {
                    s.placed();
                    blocks.add(turns.size() - 1);
                }
            }
            for (int b = 1; b < blocks.size(); b++) {
                for (int i = Math.max(0, blocks.get(b - 1) - 1); i <= blocks.get(b - 1) + 1; i++) {
                    for (int j = Math.max(i + 1, blocks.get(b) - 1); j <= blocks.get(b) + 1; j++) {
                        if (j >= turns.size()) continue;
                        assertTrue(Math.abs(turns.get(i) - turns.get(j)) > 1.0E-4, "turns " + i + " and " + j);
                    }
                }
            }
        }
    }
}
