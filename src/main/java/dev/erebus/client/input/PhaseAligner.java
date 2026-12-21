package dev.erebus.client.input;

import java.util.function.LongSupplier;

/**
 * Works out how much later the client should tick so that the server's answer to a click is there before the next
 * client tick. A click goes out in a client tick, waits for the start of the server's next tick and is answered when
 * that tick's work is done; the client looks at the answer at the start of its own next tick. How long that takes
 * depends on where the server's ticks lie between the client's: a random offset for each join, the same from then on.
 * When the answer comes in just after a client tick, it is seen a whole tick late, every time. Ticking a little later
 * once moves every click closer to the server's next tick, and so every answer earlier, by the same amount.
 *
 * <p>Only at very low ping: with more of it the answer takes more than a tick wherever the clocks stand.
 */
public final class PhaseAligner {
    private static final double TICK_MS = 50;
    private static final double MAX_PING_MS = 35;
    /** Answers a shift is judged from, and how many of them must have been late. */
    private static final int SAMPLES = 8;
    private static final int LATE = 2;
    /** A shift this small, or this close to a whole tick, gains nothing. */
    private static final double MIN_SHIFT_MS = 3;
    private static final long REST_NANOS = 10_000_000_000L;
    /** What a server needs at least on top of the ping to answer: the work of its tick. */
    private static final double SERVER_WORK_MS = 5;
    /** Below this agreement (0 to 1) the answers come at any time, and there is no offset to correct. */
    private static final double MIN_AGREEMENT = 0.5;

    private final LongSupplier nanos;
    private final double[] answers = new double[SAMPLES];
    private final boolean[] late = new boolean[SAMPLES];
    private int count;
    private boolean shifted;
    private long shiftedAt;
    /** Shifts made without the answers coming in time yet, added up, and how many were late before the first. */
    private double moved;
    private int latesBefore;
    /** Those shifts were taken back: no offset helps here, so there are no more until the next {@link #reset}. */
    private boolean gaveUp;

    public PhaseAligner(LongSupplier nanos) {
        this.nanos = nanos;
    }

    /** One answer: how long after the click it arrived, and how many client ticks after the click it was seen. */
    public void sample(double answerMs, int answerTicks) {
        answers[count % SAMPLES] = answerMs;
        late[count % SAMPLES] = answerTicks > 1;
        count++;
    }

    /** Forgets the samples: the clocks no longer stand as they did. Two shifts still stay ten seconds apart. */
    public void reset() {
        count = 0;
        moved = 0;
        gaveUp = false;
    }

    /**
     * How many milliseconds later the client should tick from now on, or 0 to leave it alone. A shift counts as made:
     * the samples start over.
     *
     * @param frameMs the usual time between two frames: the client only ticks, and only looks at answers, in a frame
     */
    public double shift(double pingMs, double frameMs) {
        if (gaveUp || !(pingMs <= MAX_PING_MS) || count < SAMPLES) return 0;
        if (shifted && nanos.getAsLong() - shiftedAt < REST_NANOS) return 0;
        int lates = 0;
        double smallest = Double.MAX_VALUE;
        double sin = 0;
        double cos = 0;
        for (int i = 0; i < SAMPLES; i++) {
            if (late[i]) lates++;
            smallest = Math.min(smallest, answers[i]);
            double angle = answers[i] / TICK_MS * 2 * Math.PI;
            sin += Math.sin(angle);
            cos += Math.cos(angle);
        }
        if (lates < LATE) {
            moved = 0; // in time: whatever was moved was right
            return 0;
        }
        if (Math.hypot(sin, cos) / SAMPLES < MIN_AGREEMENT) return 0;
        // on a circle, so answers on both sides of a tick's edge average to the edge and not to the middle of the tick
        double mean = floorMod(Math.atan2(sin, cos) / (2 * Math.PI) * TICK_MS);

        double guard = Math.clamp(1.5 * frameMs + 3, 4, 20);
        double latest = TICK_MS - guard;
        // An answer waits less than a whole tick for the server's, so one that took longer than a tick shows that the
        // server can't answer any sooner than what it took beyond it, whatever the ping says (a slow server tick).
        double earliest = Math.min(Math.max(pingMs + SERVER_WORK_MS, median() - TICK_MS), smallest);
        // no time that is safe with this ping and frame rate: a shift could only move the trouble
        if (latest - earliest < frameMs / 2) return takeBack(lates);
        // the usual answer already comes in good time: the late ones were lag, which no shift cures
        if (mean >= earliest + guard / 2 && mean <= latest) return takeBack(lates);
        double shift = floorMod(mean - (earliest + latest) / 2);
        if (shift < MIN_SHIFT_MS || shift > TICK_MS - MIN_SHIFT_MS) return takeBack(lates);
        if (moved == 0) latesBefore = lates;
        moved += shift;
        return made(shift);
    }

    /** A server slower than it looked can leave more answers late than before a shift: back to where it was, then. */
    private double takeBack(int lates) {
        if (moved == 0 || lates <= latesBefore) return 0;
        gaveUp = true;
        return made(floorMod(-moved));
    }

    private double made(double shift) {
        shifted = true;
        shiftedAt = nanos.getAsLong();
        count = 0;
        return shift;
    }

    private double median() {
        double[] sorted = answers.clone();
        java.util.Arrays.sort(sorted);
        return (sorted[SAMPLES / 2 - 1] + sorted[SAMPLES / 2]) / 2;
    }

    private static double floorMod(double ms) {
        return ms - Math.floor(ms / TICK_MS) * TICK_MS;
    }
}
