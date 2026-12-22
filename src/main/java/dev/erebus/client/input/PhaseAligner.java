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
 * <p>Moved too far, the clicks miss that server tick, and how far is too far depends on the server's own work, which
 * can't be seen from here. So a shift is a trial: when answers still come late where it put them, it is taken back and
 * that was the only try.
 *
 * <p>Only at very low ping: with more of it the answer takes more than a tick wherever the clocks stand.
 */
public final class PhaseAligner {
    private static final double TICK_MS = 50;
    private static final double MAX_PING_MS = 35;
    /** Answers are aimed to come at least this long before the next client tick is due, for a server a little late. */
    private static final double SPARE_MS = 8;
    /** What a server needs at least on top of the ping to answer: the work of its tick. */
    private static final double SERVER_WORK_MS = 5;
    /** A shift this small, or this close to a whole tick, gains nothing. */
    private static final double MIN_SHIFT_MS = 3;
    /** After a shift, answers this close to the aim are where the shift put them. Further off, the clocks moved. */
    private static final double THERE_MS = 10;
    /** This many answers, half of them late, are enough to try a shift. */
    private static final int QUICK_SAMPLES = 8;
    /**
     * Anything else is judged over this long. Frames and ticks drift against each other (at 60 fps over some 8 s), and
     * an offset can look bad for a few seconds and be good for the rest.
     */
    private static final long WINDOW_NANOS = 10_000_000_000L;
    private static final int WINDOW_SAMPLES = 40;
    /** The share of late answers that is put down to stray lag, before a shift and after one. */
    private static final double CLEAN = 0.02;
    private static final double KEEP = 0.06;

    private final LongSupplier nanos;
    /** All shifts since the last {@link #reset} together, and whether they were taken back: then there are no more. */
    private double moved;
    private boolean gaveUp;
    private boolean shifted;
    private long shiftedAt;

    // the answers since the last shift or judgement
    private int count;
    private int late;
    private long since;
    private double smallest;
    private double sin;
    private double cos;

    public PhaseAligner(LongSupplier nanos) {
        this.nanos = nanos;
    }

    /**
     * One answer.
     *
     * @param answerMs    how long after the click's client tick was due it arrived. The tick itself comes up to a
     *                    frame later than due, and that part differs from click to click.
     * @param answerTicks how many client ticks after the click it was seen
     */
    public void sample(double answerMs, int answerTicks) {
        if (count == 0) {
            since = nanos.getAsLong();
            smallest = answerMs;
            late = 0;
            sin = 0;
            cos = 0;
        }
        count++;
        if (answerTicks > 1) late++;
        smallest = Math.min(smallest, answerMs);
        double angle = answerMs / TICK_MS * 2 * Math.PI;
        sin += Math.sin(angle);
        cos += Math.cos(angle);
    }

    /** Forgets everything measured: the clocks no longer stand as they did. Shifts still stay ten seconds apart. */
    public void reset() {
        count = 0;
        moved = 0;
        gaveUp = false;
    }

    /**
     * How many milliseconds later the client should tick from now on, or 0 to leave it alone. Asked after every
     * {@link #sample}; a shift counts as made.
     *
     * @param frameMs the usual time between two frames: a client tick, and so a click, comes up to this much late
     */
    public double shift(double pingMs, double frameMs) {
        if (gaveUp || count == 0 || !(pingMs <= MAX_PING_MS)) return 0;
        long now = nanos.getAsLong();
        double lateShare = (double) late / count;
        boolean full = count >= WINDOW_SAMPLES && now - since >= WINDOW_NANOS;
        boolean act = full ? lateShare > (moved > 0 ? KEEP : CLEAN)
                : moved == 0 && count >= QUICK_SAMPLES && lateShare >= 0.5;
        double shift = 0;
        if (act && (!shifted || now - shiftedAt >= WINDOW_NANOS)) {
            shift = toTarget(pingMs, frameMs, moved > 0 ? THERE_MS : MIN_SHIFT_MS);
            if (shift == 0 && moved > 0) {
                // late although they come when they should: the clicks miss the server's tick now
                gaveUp = true;
                shift = TICK_MS - moved % TICK_MS;
            }
        }
        if (shift > 0) {
            moved += shift;
            shifted = true;
            shiftedAt = now;
        }
        if (full || shift > 0) count = 0;
        return shift;
    }

    /**
     * The shift that brings the usual answer to where it is safest, or 0 when it is there (within {@code nearMs}) or
     * the server can't answer that early.
     */
    private double toTarget(double pingMs, double frameMs, double nearMs) {
        // the click may come a whole frame late and must still catch its server tick
        double earliest = pingMs + SERVER_WORK_MS + frameMs;
        // Between that and the next client tick, two thirds of the way: a server slower than assumed, which can't be
        // seen from here, makes clicks miss its tick, and that costs more than an answer now and then coming late.
        double target = TICK_MS - Math.max(SPARE_MS, (TICK_MS - earliest) / 3);
        // An answer waits less than a tick for the server's, so one that took longer shows that the server can't answer
        // sooner than what it took beyond that, whatever the ping says.
        if (Math.max(earliest, smallest - TICK_MS) > target) return 0;
        // on a circle, so answers on both sides of a tick's edge average to the edge and not to the middle of the tick
        double mean = Math.atan2(sin, cos) / (2 * Math.PI) * TICK_MS;
        double shift = mean - target;
        shift -= Math.floor(shift / TICK_MS) * TICK_MS;
        return shift < nearMs || shift > TICK_MS - nearMs ? 0 : shift;
    }
}
