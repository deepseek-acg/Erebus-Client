package dev.erebus.client.module.combat.bow;

import java.util.ArrayDeque;
import java.util.Arrays;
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
    /** How much a gap's distance from the candidate's grid costs, against a lost packet or a drift tick at 1. */
    private static final double SCATTER_WEIGHT = 0.5;
    /** The cost of any candidate but {@link #DEFAULT_INTERVAL}, so that thin evidence keeps the vanilla value. */
    private static final double OFF_DEFAULT_COST = 0.5;
    /** Fewer teaching gaps than this cannot tell jitter from a real interval: the default stands. */
    private static final int MIN_TEACHING_GAPS = 3;
    /**
     * Blocks a tick past any walk, sprint-jump or knock: a faster move between two arrivals is a teleport (a pearl, an
     * anticheat setback, /tp). Filled in, it would read as velocity, and the paths would start from it.
     */
    private static final double TELEPORT_SPEED = 3;

    /** What the server showed of the opponent on one tick; the position is their feet. */
    public record Sample(int tick, double x, double y, double z, boolean onGround, float yaw, boolean sprinting,
                         boolean sneaking, int hurtTime) {
    }

    /** An arrival as {@link #arrive} got it: the tick it came on, and the sample as stored (snapped tick). */
    private record Arrival(int rawTick, Sample sample) {
    }

    private final ArrayDeque<Sample> samples = new ArrayDeque<>();

    private boolean teleportRestart;
    /** The last {@link #ARRIVALS} arrivals, newest first. */
    private final ArrayDeque<Arrival> arrivals = new ArrayDeque<>();
    /**
     * The raw gaps (1 to {@link #MAX_INTERVAL_GAP} ticks) before the last moved arrivals, newest first, as many as an
     * {@link #ARRIVALS} window has. A still target's samples come {@code BowAim}'s still period apart, not one update
     * interval, and would teach that period; so only arrivals whose position changed count.
     */
    private final ArrayDeque<Integer> movedGaps = new ArrayDeque<>();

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
     * too) starts again from {@code s}, and so it does after a move faster than {@link #TELEPORT_SPEED}, keeping the
     * update interval. Returns how many ticks were added.
     */
    public int arrive(Sample s) {
        if (samples.isEmpty()) {
            teleportRestart = false;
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
        Integer taught = moved && rawGap >= 1 && rawGap <= MAX_INTERVAL_GAP ? rawGap : null;
        int interval = interval(taught);
        int step = Math.abs(gap - interval) <= 1 ? interval : gap;
        if (step > MAX_FILL) {
            teleportRestart = false;
            samples.clear();
            arrivals.clear();
            movedGaps.clear();
            add(s);
            addArrival(s.tick(), s);
            return 1;
        }
        double dist = Math.sqrt(Math.pow(s.x() - last.x(), 2) + Math.pow(s.y() - last.y(), 2)
                + Math.pow(s.z() - last.z(), 2));
        if (teleported(dist, step)) {
            // the update interval belongs to the connection, not the body, so it is kept
            teleportRestart = true;
            samples.clear();
            arrivals.clear();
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

    /** Whether a move of {@code dist} blocks over {@code ticks} ticks is faster than {@link #TELEPORT_SPEED}. */
    public static boolean teleported(double dist, int ticks) {
        return dist > TELEPORT_SPEED * ticks;
    }

    /**
     * The update interval in ticks, chosen from the raw gaps before the last moved arrivals and {@code newGap} (that
     * of the arrival being added, null when it teaches nothing), without looking at the previous estimate. An earlier
     * version counted each gap as a number of intervals <em>of the current estimate</em> and took the ratio of the
     * sums; that is self-referential, and 1 was a fixed point: at 1 every gap spans exactly itself, the ratio is 1
     * for ever, and a single jittered 1-tick gap at the start locked the interval there, so every 3-tick span of a
     * steady walker read as a slowdown. Now every candidate is scored against the raw gaps, see {@link #cost}.
     */
    private int interval(Integer newGap) {
        int[] gaps = new int[ARRIVALS];
        int n = 0;
        if (newGap != null) gaps[n++] = newGap;
        for (int gap : movedGaps) {
            if (n == gaps.length) break;
            gaps[n++] = gap;
        }
        return chooseInterval(Arrays.copyOf(gaps, n));
    }

    /**
     * The candidate interval in 1 to {@link #MAX_INTERVAL_GAP} with the lowest {@link #cost} for {@code gaps}, the
     * default with fewer than {@link #MIN_TEACHING_GAPS} of them. Ties go to the default if it is among them, else
     * to the smaller candidate.
     */
    static int chooseInterval(int[] gaps) {
        if (gaps.length < MIN_TEACHING_GAPS) return DEFAULT_INTERVAL;
        int best = DEFAULT_INTERVAL;
        double bestCost = cost(DEFAULT_INTERVAL, gaps);
        for (int candidate = 1; candidate <= MAX_INTERVAL_GAP; candidate++) {
            double c = cost(candidate, gaps);
            if (c < bestCost) {
                best = candidate;
                bestCost = c;
            }
        }
        return best;
    }

    /**
     * What {@code interval} costs as the explanation of {@code gaps}. A gap of g ticks spans k = max(1, ceil(g / I -
     * 0.5)) intervals: a half-interval tie is one, a packet a tick late is jitter and the next gap pays it back; a
     * gap of two intervals comes from two packets landing in one client tick, which leaves only the second. The cost
     * adds the packets that would have been lost (the sum of k less the gaps), the drift of the gaps' sum from the
     * grid (jitter pays itself back, so the sum must fit), half the distance of single gaps from the grid, and a
     * little for being not the default.
     */
    private static double cost(int interval, int[] gaps) {
        int ticks = 0;
        int spanned = 0;
        int scatter = 0;
        for (int g : gaps) {
            int k = Math.max(1, (int) Math.ceil((double) g / interval - 0.5));
            ticks += g;
            spanned += k;
            scatter += Math.abs(g - k * interval);
        }
        int missing = spanned - gaps.length;
        int drift = Math.abs(ticks - interval * spanned);
        return missing + drift + SCATTER_WEIGHT * scatter + (interval != DEFAULT_INTERVAL ? OFF_DEFAULT_COST : 0);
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
    /**
     * Whether the history last started again because of a teleport (not a first sighting or a long gap). While the
     * client glides the body to its new spot, its tick moves are that glide, not a velocity worth leading.
     */
    public boolean restartedByTeleport() {
        return teleportRestart;
    }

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
