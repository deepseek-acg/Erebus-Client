package dev.erebus.client.module.combat.bow;

import java.util.ArrayDeque;
import java.util.Iterator;

/** The last few ticks of one opponent's server-side motion, newest first, for guessing the keys they hold. */
public final class MotionTrack {
    private static final int CAPACITY = 60;
    /**
     * Gaps up to this many ticks are filled in by {@link #arrive}; a longer one means the opponent was out of sight,
     * and a straight line across it would read as keys they never pressed.
     */
    private static final int MAX_FILL = 10;
    /** Arrivals kept, for the update interval and for guessing keys per arrival. */
    private static final int ARRIVALS = 8;
    /** Raw gaps between arrivals up to this many ticks count towards the update interval. */
    private static final int MAX_INTERVAL_GAP = 4;
    /** The update interval before any gap is seen: the server sends a player's position every second tick. */
    private static final int DEFAULT_INTERVAL = 2;

    /** What the server showed of the opponent on one tick; the position is their feet. */
    public record Sample(int tick, double x, double y, double z, boolean onGround, float yaw, boolean sprinting,
                         boolean sneaking, int hurtTime) {
    }

    /** An arrival as {@link #arrive} got it: the tick it came on, and the sample as stored (snapped tick). */
    private record Arrival(int rawTick, Sample sample) {
    }

    /** A raw gap between arrivals, and how many update intervals it was taken to span. */
    private record Gap(int ticks, int intervals) {
    }

    private final ArrayDeque<Sample> samples = new ArrayDeque<>();
    /** The last {@link #ARRIVALS} arrivals, newest first. */
    private final ArrayDeque<Arrival> arrivals = new ArrayDeque<>();
    /**
     * The raw gaps (1 to {@link #MAX_INTERVAL_GAP} ticks) before the last moved arrivals, newest first, as many as an
     * {@link #ARRIVALS} window has. A still target's samples come {@code BowAim}'s still period apart, not one update
     * interval, and would teach that period; so only arrivals whose position changed count.
     */
    private final ArrayDeque<Gap> movedGaps = new ArrayDeque<>();

    /** Records a tick, forgetting the oldest beyond the last 60. */
    private void add(Sample s) {
        samples.addFirst(s);
        if (samples.size() > CAPACITY) samples.removeLast();
    }

    private void addArrival(int rawTick, Sample stored) {
        arrivals.addFirst(new Arrival(rawTick, stored));
        if (arrivals.size() > ARRIVALS) arrivals.removeLast();
    }

    /**
     * Records a position that arrived on {@code s.tick()}, filling the ticks since the last arrival in a straight
     * line. The server sends a player's position only every second tick, so without the fill the moves would read as
     * nothing, then double, and no keys could be inferred. The filled ticks take {@code s}'s flags.
     * <p>
     * Network jitter delivers those positions 3, 1 or 1, 3 client ticks apart; filled as they came, a steady walk
     * would read as slow, slow, slow, then fast, i.e. fake stops and pushes. So an arrival within a tick of the
     * learned update interval after the last one is taken as one interval after it: it is stored at the last
     * arrival's stored tick plus the interval, not at {@code s.tick()}. Since the gap is measured from the stored
     * tick, the stored tick never drifts more than one tick from the arrival tick. A gap further off the interval is
     * real (a still target sends nothing) and kept as it came. Only arrivals that moved teach the interval; unmoved
     * ones (a still target's samples) snap and fill all the same.
     * <p>
     * An arrival not newer than the last is ignored; after a gap over {@link #MAX_FILL} ticks the history (arrivals
     * too) starts again from {@code s}. Returns how many ticks were added.
     */
    public int arrive(Sample s) {
        if (samples.isEmpty()) {
            add(s);
            addArrival(s.tick(), s);
            return 1;
        }
        Sample last = samples.peekFirst();
        int gap = s.tick() - last.tick();
        if (gap <= 0) return 0;
        Arrival prev = arrivals.peekFirst();
        int rawGap = s.tick() - prev.rawTick();
        Sample p = prev.sample();
        boolean moved = s.x() != p.x() || s.y() != p.y() || s.z() != p.z();
        Gap taught = moved && rawGap >= 1 && rawGap <= MAX_INTERVAL_GAP ? spanned(rawGap) : null;
        int interval = interval(taught);
        int step = Math.abs(gap - interval) <= 1 ? interval : gap;
        if (step > MAX_FILL) {
            samples.clear();
            arrivals.clear();
            movedGaps.clear();
            add(s);
            addArrival(s.tick(), s);
            return 1;
        }
        Sample stored = new Sample(last.tick() + step, s.x(), s.y(), s.z(), s.onGround(), s.yaw(), s.sprinting(),
                s.sneaking(), s.hurtTime());
        for (int i = 1; i < step; i++) {
            double f = (double) i / step;
            add(new Sample(last.tick() + i, last.x() + (s.x() - last.x()) * f, last.y() + (s.y() - last.y()) * f,
                    last.z() + (s.z() - last.z()) * f, s.onGround(), s.yaw(), s.sprinting(), s.sneaking(),
                    s.hurtTime()));
        }
        add(stored);
        addArrival(s.tick(), stored);
        if (taught != null) {
            movedGaps.addFirst(taught);
            if (movedGaps.size() >= ARRIVALS) movedGaps.removeLast();
        }
        return step;
    }

    /**
     * {@code ticks} as a number of update intervals of the interval learned so far, at least one. Two packets landing
     * in one client tick leave only the second, so a gap of two intervals comes without the short gap that would pay
     * it back, and counted as one it would stretch the interval. A half-interval tie (3 ticks at 2) is one: a packet
     * a tick late is jitter, and the next gap pays it back.
     */
    private Gap spanned(int ticks) {
        int interval = interval(null);
        return new Gap(ticks, Math.max(1, (int) Math.ceil((double) ticks / interval - 0.5)));
    }

    /**
     * The update interval in ticks, learned from the raw gaps before the last moved arrivals and {@code newGap} (that
     * of the arrival being added, null when it teaches nothing): their ticks over the intervals they span, rounded,
     * 2 (vanilla's for players) with none. A sum over the window and not a median, because jitter alternates: gaps
     * of 3, 1, 3 have the median 3 while the interval is 2, and a late arrival's long gap is always paid back by the
     * next one's short gap, so the window's ratio stays within a fraction of a tick of the interval. Gaps over
     * {@link #MAX_INTERVAL_GAP} ticks are pauses, not the interval, and are never stored.
     */
    private int interval(Gap newGap) {
        int ticks = 0;
        int intervals = 0;
        int left = ARRIVALS - 1;
        if (newGap != null) {
            ticks += newGap.ticks();
            intervals += newGap.intervals();
            left--;
        }
        for (Gap gap : movedGaps) {
            if (left-- <= 0) break;
            ticks += gap.ticks();
            intervals += gap.intervals();
        }
        if (intervals == 0) return DEFAULT_INTERVAL;
        return Math.max(1, (int) Math.round((double) ticks / intervals));
    }

    /** How many arrivals are held, at most {@link #ARRIVALS}. */
    public int arrivals() {
        return arrivals.size();
    }

    /** The arrival {@code back} arrivals before the newest (0 = newest), as stored: its tick is the snapped one. */
    public Sample arrival(int back) {
        if (back < 0 || back >= arrivals.size()) throw new IndexOutOfBoundsException("back " + back);
        Iterator<Arrival> it = arrivals.iterator();
        for (int i = 0; i < back; i++) it.next();
        return it.next().sample();
    }

    /** How many ticks are held. */
    public int size() {
        return samples.size();
    }

    /** The sample {@code back} ticks before the newest (0 = newest). */
    public Sample get(int back) {
        if (back < 0 || back >= samples.size()) throw new IndexOutOfBoundsException("back " + back);
        Iterator<Sample> it = samples.iterator();
        for (int i = 0; i < back; i++) it.next();
        return it.next();
    }
}
