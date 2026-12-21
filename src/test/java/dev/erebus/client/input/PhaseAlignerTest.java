package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the client's tick is shifted, and what is left of it, on simulated client and server clocks. */
class PhaseAlignerTest {
    private static final double FRAME = 7;
    private static final double SERVER_TICK = 5;
    private static final long SECOND = 1_000_000_000L;
    /** Two thirds of the way from the earliest answer (5 ms of work, a click 7 ms late) to the next tick at 50 ms. */
    private static final double TARGET = 12 + 38 * 2 / 3.0;
    /** Every trial is over by then: a shift, ten seconds of answers, and taking it back. */
    private static final double SETTLED = 60_000;

    private long now;
    private final PhaseAligner aligner = new PhaseAligner(() -> now);

    /**
     * A client that clicks the next crystal in the tick it sees the last one, against a server that handles clicks at
     * the start of its tick and sends the answer when that tick's work is done. The client's timer is vanilla's: time
     * adds up to ticks in a residual, less what {@link TickPhase#share} holds back.
     */
    private static final class Clocks {
        final PhaseAligner aligner = new PhaseAligner(() -> (long) (this.time * 1e6));
        final Random random;
        final double offset;
        final double pingMs;
        final double frameMs;
        final double serverMs;
        /** How far a frame and a server tick may be off their usual time, as a share of it. */
        double frameJitter;
        double serverJitter;
        boolean lineUp = true;
        double time;
        double residual;
        double pending;
        int tick;
        double tickDue;
        double answerAt;
        int clickTick;
        boolean sampled;
        int shifts;
        int answers;
        int late;

        Clocks(double offset, double pingMs, double frameMs, double serverMs) {
            this.random = new Random((long) offset);
            this.offset = offset;
            this.pingMs = pingMs;
            this.frameMs = frameMs;
            this.serverMs = serverMs;
            click();
        }

        Clocks jitter(double frame, double server) {
            frameJitter = frame;
            serverJitter = server;
            return this;
        }

        private double about(double ms, double jitter) {
            return ms * (1 + jitter * (2 * random.nextDouble() - 1));
        }

        private void click() {
            double handled = offset + Math.ceil((time + pingMs / 2 - offset) / 50) * 50;
            answerAt = handled + about(serverMs, serverJitter) + pingMs / 2;
            tickDue = time - residual * 50;
            clickTick = tick;
            sampled = pending <= 0;
        }

        Clocks run(double ms) {
            answers = 0;
            late = 0;
            for (double end = time + ms; time < end; ) {
                double frame = about(frameMs, frameJitter);
                time += frame;
                double held = TickPhase.share(pending, frame);
                pending -= held;
                residual += (frame - held) / 50;
                if (residual < 1) continue;
                residual -= 1;
                tick++;
                if (answerAt <= time) answered();
            }
            return this;
        }

        private void answered() {
            int took = tick - clickTick;
            answers++;
            if (took > 1) late++;
            if (sampled && lineUp) {
                aligner.sample(answerAt - tickDue, took);
                double ms = aligner.shift(pingMs, frameMs);
                assertTrue(ms >= 0 && ms < 50);
                if (ms > 0) {
                    shifts++;
                    pending = ms;
                }
            }
            click();
        }
    }

    @Test
    void everyOffsetEndsWithOneTickAnswers() {
        for (double frame : new double[]{FRAME, 16.7}) {
            for (int offset = 0; offset < 50; offset++) {
                String at = "frame " + frame + " offset " + offset;
                Clocks c = new Clocks(offset, 0, frame, SERVER_TICK).run(SETTLED).run(60_000);
                assertEquals(0, c.late, "late answers, " + at);
                assertTrue(c.answers >= 1190, at + ": " + c.answers + " answers in a minute");
                assertTrue(c.shifts <= 1, at + ": " + c.shifts + " shifts");
            }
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
        int lucky = 0;
        for (int offset = 0; offset < 50; offset++) {
            Clocks without = new Clocks(offset, 0, FRAME, SERVER_TICK);
            without.lineUp = false;
            if (without.run(30_000).late > 0) continue;
            lucky++;
            assertEquals(0, new Clocks(offset, 0, FRAME, SERVER_TICK).run(30_000).shifts, "offset " + offset);
        }
        assertTrue(lucky >= 35, lucky + " offsets");
    }

    /**
     * With uneven frames and server ticks, over the frame rates, server tick times and pings around where a shift stops
     * paying: no offset may end up clearly slower than it is without the shifting. Measured over ten minutes each, as
     * frames and ticks drifting against each other change the rate for a minute at a time.
     */
    @Test
    void neverClearlySlowerThanNotShifting() {
        double[][] pingAndServer = {{0, 25}, {5, 20}, {10, 16}, {10, 20}, {15, 12}, {15, 16}, {15, 20}, {20, 12},
                {25, 5}, {35, 1}};
        double minutes = 10;
        for (double frame : new double[]{FRAME, 16.7}) {
            for (double[] ps : pingAndServer) {
                for (int offset = 0; offset < 50; offset++) {
                    Clocks on = new Clocks(offset, ps[0], frame, ps[1]).jitter(0.15, 0.4).run(SETTLED);
                    if (on.shifts == 0) continue; // the same run as without
                    on.run(minutes * 60_000);
                    Clocks off = new Clocks(offset, ps[0], frame, ps[1]).jitter(0.15, 0.4);
                    off.lineUp = false;
                    off.run(SETTLED).run(minutes * 60_000);
                    double lost = (off.answers - on.answers) / (minutes * 60);
                    assertTrue(lost <= 0.5, "frame " + frame + " ping " + ps[0] + " server " + ps[1] + " offset "
                            + offset + ": " + lost + " crystals a second lost, " + on.shifts + " shifts");
                }
            }
        }
    }

    /** {@code n} answers, one every 100 ms. */
    private void samples(int n, double ms, int ticks) {
        for (int i = 0; i < n; i++) {
            now += SECOND / 10;
            aligner.sample(ms, ticks);
        }
    }

    @Test
    void eightAnswersHalfOfThemLateAreEnough() {
        samples(7, 55, 2);
        assertEquals(0, aligner.shift(0, FRAME));
        aligner.reset();
        samples(5, 49, 1);
        samples(3, 53, 2);
        assertEquals(0, aligner.shift(0, FRAME));
        samples(2, 53, 2);
        assertTrue(aligner.shift(0, FRAME) > 0);
    }

    @Test
    void fewerLateOnesTakeTenSecondsToActOn() {
        samples(85, 48, 1);
        samples(10, 52, 2);
        assertEquals(0, aligner.shift(0, FRAME));
        samples(10, 48, 1);
        assertTrue(aligner.shift(0, FRAME) > 0);
    }

    @Test
    void strayLateAnswersDoNotShift() {
        samples(108, 48, 1);
        samples(2, 95, 2);
        assertEquals(0, aligner.shift(0, FRAME));
    }

    @Test
    void shiftsAnswersToTheTarget() {
        samples(8, 55, 2);
        assertEquals(55 - TARGET, aligner.shift(0, FRAME), 1e-6);
    }

    @Test
    void answersOnBothSidesOfTheTickAveragePastTheEdge() {
        samples(4, 48, 1);
        samples(4, 54, 2); // 54 is 4 ms into the next tick: the mean is 51, not 25
        assertEquals(51 - TARGET, aligner.shift(0, FRAME), 0.1);
    }

    @Test
    void aShiftThatHelpedIsKept() {
        samples(8, 55, 2);
        assertTrue(aligner.shift(0, FRAME) > 0);
        for (int window = 0; window < 5; window++) {
            samples(110, TARGET, 1);
            assertEquals(0, aligner.shift(0, FRAME));
        }
    }

    @Test
    void aShiftWithLateAnswersAfterItIsTakenBackAndEndsTheTrying() {
        samples(8, 55, 2);
        double shift = aligner.shift(20, FRAME);
        assertTrue(shift > 0);
        // the server needs longer than it seemed: the clicks miss its tick and are answered in the one after
        samples(90, 55 - shift + 50, 2);
        assertEquals(0, aligner.shift(20, FRAME), "not before ten seconds of answers");
        samples(20, 55 - shift + 50, 2);
        assertEquals(50 - shift, aligner.shift(20, FRAME), 1e-6);
        samples(300, 55, 2);
        assertEquals(0, aligner.shift(20, FRAME));
        aligner.reset(); // another world, other clocks
        samples(8, 55, 2);
        assertTrue(aligner.shift(20, FRAME) > 0);
    }

    @Test
    void aServerWhoseClockMovedGetsAnotherShift() {
        samples(8, 55, 2);
        assertEquals(55 - TARGET, aligner.shift(0, FRAME), 1e-6);
        samples(110, TARGET, 1);
        assertEquals(0, aligner.shift(0, FRAME));
        samples(110, TARGET + 20, 2); // its ticks now come 20 ms later than they did
        assertEquals(20, aligner.shift(0, FRAME), 1e-6);
    }

    @Test
    void oneShiftInTenSecondsAlsoAcrossAReset() {
        samples(8, 55, 2);
        assertTrue(aligner.shift(0, FRAME) > 0);
        aligner.reset();
        samples(90, 55, 2);
        assertEquals(0, aligner.shift(0, FRAME));
        samples(10, 55, 2);
        assertTrue(aligner.shift(0, FRAME) > 0);
    }

    @Test
    void noShiftWhenTheServerCannotAnswerInTime() {
        // 35 ms of ping, the server's work and a click a frame late leave less than the 8 ms to spare
        samples(8, 60, 2);
        assertEquals(0, aligner.shift(35, FRAME));
        // answers of 120 ms can't be from a server 5 ms away, whatever the tab list says
        aligner.reset();
        samples(8, 120, 3);
        assertEquals(0, aligner.shift(5, FRAME));
    }
}
