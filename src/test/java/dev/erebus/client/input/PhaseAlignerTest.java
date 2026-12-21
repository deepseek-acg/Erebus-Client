package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the client's tick is shifted, and that one shift is enough, on simulated client and server clocks. */
class PhaseAlignerTest {
    private static final double FRAME = 7;
    private static final double SERVER_TICK = 5;
    private static final long SECOND = 1_000_000_000L;

    private long now;
    private final PhaseAligner aligner = new PhaseAligner(() -> now);

    /**
     * A client that clicks the next crystal in the tick it sees the last one, against a server that handles clicks at
     * the start of its tick and sends the answer when that tick's work is done. The client's timer is vanilla's: time
     * adds up to ticks in a residual, less what {@link TickPhase#share} holds back.
     */
    private static final class Clocks {
        final PhaseAligner aligner = new PhaseAligner(() -> (long) (this.time * 1e6));
        final double offset;
        final double pingMs;
        final double frameMs;
        final double serverMs;
        boolean lineUp = true;
        double time;
        double residual;
        double pending;
        int tick;
        double clickAt;
        int clickTick;
        boolean sampled;
        int shifts;
        double shiftedMs;
        int answers;
        int late;

        Clocks(double offset, double pingMs, double frameMs, double serverMs) {
            this.offset = offset;
            this.pingMs = pingMs;
            this.frameMs = frameMs;
            this.serverMs = serverMs;
        }

        /** When the answer to the last click reaches the client. */
        double answerAt() {
            double handled = offset + Math.ceil((clickAt + pingMs / 2 - offset) / 50) * 50;
            return handled + serverMs + pingMs / 2;
        }

        Clocks run(double ms) {
            answers = 0;
            late = 0;
            for (double end = time + ms; time < end; ) {
                time += frameMs;
                double held = TickPhase.share(pending, frameMs);
                pending -= held;
                residual += (frameMs - held) / 50;
                if (residual < 1) continue;
                residual -= 1;
                tick++;
                if (answerAt() <= time) answered();
            }
            return this;
        }

        private void answered() {
            int took = tick - clickTick;
            answers++;
            if (took > 1) late++;
            if (sampled && lineUp) {
                aligner.sample(answerAt() - clickAt, took);
                double ms = aligner.shift(pingMs, frameMs);
                if (ms > 0) {
                    shifts++;
                    shiftedMs += ms;
                    pending = ms;
                }
            }
            clickAt = time;
            clickTick = tick;
            sampled = pending <= 0;
        }
    }

    @Test
    void everyOffsetEndsWithOneTickAnswers() {
        for (int offset = 0; offset < 50; offset++) {
            Clocks c = new Clocks(offset, 0, FRAME, SERVER_TICK).run(3000);
            assertTrue(c.shiftedMs < 50, "offset " + offset);
            c.run(20_000);
            assertEquals(0, c.late, "late answers at offset " + offset);
            assertTrue(c.answers >= 390, "offset " + offset + ": " + c.answers + " answers in 20 s");
            assertTrue(c.shifts <= 1, "offset " + offset + ": " + c.shifts + " shifts");
        }
    }

    @Test
    void pingAboveTheLimitNeverShifts() {
        for (int offset = 0; offset < 50; offset++) {
            assertEquals(0, new Clocks(offset, 60, FRAME, SERVER_TICK).run(30_000).shifts, "offset " + offset);
            assertEquals(0, new Clocks(offset, 36, FRAME, SERVER_TICK).run(30_000).shifts, "offset " + offset);
        }
    }

    @Test
    void answersThatTakeOneTickAreLeftAlone() {
        for (int offset = 0; offset < 50; offset++) {
            Clocks c = new Clocks(offset, 0, FRAME, SERVER_TICK).run(2000);
            if (c.shifts > 0) continue;
            c.run(30_000);
            assertEquals(0, c.shifts, "offset " + offset);
        }
        Clocks lucky = new Clocks(20, 0, FRAME, SERVER_TICK).run(30_000);
        assertEquals(0, lucky.late);
        assertEquals(0, lucky.shifts);
    }

    /** Other frame rates, server tick times and pings: shifting may not leave fewer crystals than leaving it. */
    @Test
    void neverWorseThanNotShifting() {
        for (double frame : new double[]{2, 4.2, 7, 11}) {
            for (double server : new double[]{1, 5, 12}) {
                for (double ping : new double[]{0, 5, 10, 15, 20}) {
                    for (int offset = 0; offset < 50; offset++) {
                        Clocks on = new Clocks(offset, ping, frame, server).run(40_000).run(10_000);
                        Clocks off = new Clocks(offset, ping, frame, server);
                        off.lineUp = false;
                        off.run(40_000).run(10_000);
                        assertTrue(on.answers >= off.answers - 4, "frame " + frame + " server " + server + " ping "
                                + ping + " offset " + offset + ": " + on.answers + " from " + off.answers);
                    }
                }
            }
        }
    }

    @Test
    void aShiftThatMadeItWorseIsTakenBackOnceAndEndsTheTrying() {
        samples(4, 48, 1);
        samples(4, 52, 2);
        double shift = aligner.shift(20, FRAME);
        assertTrue(shift > 0);
        // the server needs longer than it seemed: every answer now misses its tick and lands in the one after
        now += 10 * SECOND;
        samples(8, 50 + 35, 2);
        assertEquals(50 - shift, aligner.shift(20, FRAME), 1e-6);
        now += 60 * SECOND;
        samples(8, 50, 2);
        assertEquals(0, aligner.shift(20, FRAME));
        aligner.reset(); // another world, other clocks
        samples(8, 50, 2);
        assertTrue(aligner.shift(20, FRAME) > 0);
    }

    private void samples(int n, double ms, int ticks) {
        for (int i = 0; i < n; i++) aligner.sample(ms, ticks);
    }

    @Test
    void needsEightSamplesAndTwoLateOnes() {
        samples(7, 60, 2);
        assertEquals(0, aligner.shift(0, FRAME));
        aligner.reset();
        samples(7, 49, 1);
        samples(1, 51, 2);
        assertEquals(0, aligner.shift(0, FRAME));
        samples(1, 51, 2);
        assertTrue(aligner.shift(0, FRAME) > 0);
    }

    @Test
    void shiftsToTheMiddleOfTheTimesThatAreSafe() {
        samples(8, 48, 2);
        // earliest answer 5 ms, latest safe one 50 - (1.5 * 7 + 3) = 36.5 ms: 48 goes to the middle, 20.75
        assertEquals(27.25, aligner.shift(0, FRAME), 1e-6);
    }

    @Test
    void answersOnBothSidesOfTheTickAveragePastTheEdge() {
        samples(4, 48, 1);
        samples(4, 54, 2); // 54 is 4 ms into the next tick: the mean is 51, not 25
        assertEquals(51 - 20.75, aligner.shift(0, FRAME), 0.1);
    }

    @Test
    void oneShiftInTenSecondsAlsoAcrossAReset() {
        samples(8, 48, 2);
        assertTrue(aligner.shift(0, FRAME) > 0);
        samples(8, 48, 2);
        now += 9 * SECOND;
        assertEquals(0, aligner.shift(0, FRAME));
        aligner.reset();
        samples(8, 48, 2);
        assertEquals(0, aligner.shift(0, FRAME));
        now += SECOND;
        assertTrue(aligner.shift(0, FRAME) > 0);
        now += 60 * SECOND;
        samples(7, 48, 2);
        assertEquals(0, aligner.shift(0, FRAME), "samples from before the shift are gone");
    }

    @Test
    void lagSpikesDoNotShiftAWellPlacedTick() {
        samples(6, 20, 1);
        samples(2, 95, 2);
        assertEquals(0, aligner.shift(0, FRAME));
    }

    @Test
    void scatteredAnswersDoNotShift() {
        for (double ms : new double[]{50, 62, 74, 86, 56, 68, 80, 92}) aligner.sample(ms, 2);
        assertEquals(0, aligner.shift(20, FRAME));
    }

    @Test
    void noShiftWhenNoTimeIsSafe() {
        // at 35 ms the earliest answer comes after the latest one a 7 ms frame leaves time for
        samples(8, 60, 2);
        assertEquals(0, aligner.shift(35, FRAME));
        // answers of 120 ms can't be from a server 5 ms away, whatever the tab list says
        aligner.reset();
        samples(8, 120, 3);
        assertEquals(0, aligner.shift(5, FRAME));
    }
}
