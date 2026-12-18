package dev.erebus.client.module.combat.bow;

import dev.erebus.client.module.combat.bow.InputGuess.Keys;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * What one opponent tends to do with their keys: how long they hold a strafe before reversing, how often they jump
 * when on the ground, how long they walk before letting go, and how long they stand before walking off again. Rates
 * seen so far are blended with fixed priors, so a target seen for the first time is judged on the priors and not on a
 * couple of ticks.
 */
public final class Habits {
    /**
     * Scale of the prior hold, in ticks. The prior hazard is 1/(PRIOR_HOLD + heldFor): a Lomax (mixture of rates)
     * hold, where a key already held a long time is more likely a walk than a strafe about to reverse.
     */
    private static final double PRIOR_HOLD = 10;
    private static final double PRIOR_JUMP = 0.03;
    /**
     * Scale of the prior walk, in ticks: the prior stop hazard is 1/(PRIOR_WALK + walkedFor), 0.02 at 0, falling as
     * the walk goes on for the same reason as {@link #PRIOR_HOLD}.
     */
    private static final double PRIOR_WALK = 50;
    /** Scale of the prior stand, in ticks: the prior start hazard is 1/(PRIOR_STAND + stoodFor), 0.05 at 0. */
    private static final double PRIOR_STAND = 20;
    /** The longest {@link #medianHold()}: a hold that long means no reversal is expected at all. */
    public static final int NO_REVERSAL = 40;
    /** Ended holds kept; older ones say less about what the target does now. */
    private static final int MAX_HOLDS = 12;
    /** Ended walks, and ended stands, kept, for the same reason as {@link #MAX_HOLDS}. */
    private static final int MAX_RUNS = 12;
    /** Ground ticks at which the learned jump rate gets half its full say. */
    private static final double RATE_HALF = 15;
    /** Take-offs in a row, each from the very next ground arrival, that make a target a bunny-hopper. */
    public static final int HOP_STREAK = 2;
    /** Holds or runs at least as long as asked about at which the learned hazard gets half its full say. */
    private static final double HAZARD_HALF = 2;

    /** One ended strafe hold: its length and whether it ended in a reversal (else it was cut short, i.e. censored). */
    private record Hold(int length, boolean reversed) {
    }

    private final Deque<Hold> holds = new ArrayDeque<>();
    /** Lengths of ended walks, each ended by a stop. */
    private final Deque<Integer> walks = new ArrayDeque<>();
    /** Lengths of ended stands, each ended by a start. */
    private final Deque<Integer> stands = new ArrayDeque<>();
    private double trust;
    private Keys current = new Keys(0, 0, false, false, false, false);
    private boolean any;
    private int heldFor;
    private int runStrafe;
    private int runLength;
    private int groundTicks;
    private int jumps;
    private int hopStreak;
    private int walkedFor;
    private int stoodFor;
    private Keys lastMoving;

    /** @param trust 0..1, how far learned rates outweigh the priors */
    public Habits(double trust) {
        setTrust(trust);
    }

    /** Changes the trust live. */
    public void setTrust(double trust) {
        this.trust = Math.max(0, Math.min(1, trust));
    }

    /** Records one tick of keys. A knocked tick says nothing about habits and is skipped whole. */
    public void add(Keys k, boolean onGround) {
        if (k.pushed()) return;
        if (onGround) {
            groundTicks++;
            if (k.jump()) jumps++;
        }
        boolean moves = k.forward() != 0 || k.strafe() != 0;
        // a walk is any run of movement keys, so a reversal inside it does not end it; only letting go does
        if (moves) {
            if (stoodFor > 0) keep(stands, stoodFor);
            stoodFor = 0;
            walkedFor++;
            lastMoving = k;
        } else {
            if (walkedFor > 0) keep(walks, walkedFor);
            walkedFor = 0;
            // standing before it ever moved says nothing about stop-go: a target may just be idle
            if (lastMoving != null) stoodFor++;
        }
        heldFor = any && k.forward() == current.forward() && k.strafe() == current.strafe() ? heldFor + 1 : 1;

        if (k.strafe() == runStrafe) {
            if (runStrafe != 0) runLength++;
        } else {
            if (runStrafe != 0) {
                // Only A->D / D->A is a reversal. Letting go (strafe -> 0) ends the hold without saying when a
                // reversal would have come, so it is kept as censored.
                holds.addLast(new Hold(runLength, k.strafe() == -runStrafe));
                if (holds.size() > MAX_HOLDS) holds.removeFirst();
            }
            runStrafe = k.strafe();
            runLength = runStrafe != 0 ? 1 : 0;
        }
        current = k;
        any = true;
    }

    /** Ticks the current forward and strafe keys have been unchanged; 0 before any tick. */
    public int heldFor() {
        return heldFor;
    }

    /** Ticks of the ongoing walk (any forward or strafe held, reversals included); 0 when not walking. */
    public int walkedFor() {
        return walkedFor;
    }

    /** Ticks of the ongoing stand (no movement keys, after having moved); 0 when not standing so. */
    public int stoodFor() {
        return stoodFor;
    }

    /** The keys of the latest recorded tick. */
    public Keys current() {
        return current;
    }

    /** The keys of the latest recorded tick with forward or strafe held; null before any. */
    public Keys lastMoving() {
        return lastMoving;
    }

    /**
     * The typical hold of a freshly pressed strafe: the smallest n at which the chance it is still unreversed after n
     * ticks, the product of {@code 1 - switchChance(i)} over i = 1..n, is at most one half; at most
     * {@link #NO_REVERSAL}. A path that reverses once is then reversed again after this many ticks, because a strafer
     * keeps strafing past the first reversal.
     */
    public int medianHold() {
        double survival = 1;
        for (int n = 1; n < NO_REVERSAL; n++) {
            // a fresh key has been held one tick when its first reversal chance comes, as hold lengths count
            survival *= 1 - switchChance(n);
            // the slack lets the prior's exact half at 10 count, which the rounding of the product can miss
            if (survival <= 0.5 + 1e-9) return n;
        }
        return NO_REVERSAL;
    }

    /**
     * The typical walk once keys are pressed: the smallest n at which the chance of not having stopped after n ticks,
     * the product of {@code 1 - stopChance(i)} over i = 1..n, is at most one half; at most {@link #NO_REVERSAL}. A
     * path that starts walking stops again after this many ticks, as a stop-go walker does.
     */
    public int medianWalk() {
        return median(walks, PRIOR_WALK);
    }

    /**
     * The typical stand once keys are let go, built like {@link #medianWalk()} from {@link #startChance(int)}. A path
     * that stops walks off again after this many ticks, as a stop-go walker does.
     */
    public int medianStand() {
        return median(stands, PRIOR_STAND);
    }

    private int median(Deque<Integer> runs, double priorScale) {
        double survival = 1;
        for (int n = 1; n < NO_REVERSAL; n++) {
            survival *= 1 - hazard(runs, n, priorScale);
            // the same slack as medianHold: the rounding of the product can miss an exact half
            if (survival <= 0.5 + 1e-9) return n;
        }
        return NO_REVERSAL;
    }

    /**
     * Chance the strafe changes on the next tick, given it has been held {@code heldFor} ticks. The prior falls with
     * the hold (0.1 at 0, 0.05 at 10, 0.025 at 30) because opponents differ in rhythm: the longer a key has stayed
     * down, the likelier this one is a slow or non-strafing target, so a constant rate would aim behind a walker.
     * The learned part is a survival estimate: reversals at exactly this length over all holds, reversed or cut
     * short by letting go, that lasted at least this long. Counting a release as a reversal would predict a flip
     * right where a target that walks a fixed time and stops always stops (stops are {@link #stopChance(int)}).
     */
    public double switchChance(int heldFor) {
        double prior = 1 / (PRIOR_HOLD + heldFor);
        int atLeast = 0;
        int exactly = 0;
        for (Hold hold : holds) {
            if (hold.length() >= heldFor) atLeast++;
            if (hold.length() == heldFor && hold.reversed()) exactly++;
        }
        if (atLeast == 0) return prior;
        double weight = trust * atLeast / (atLeast + HAZARD_HALF);
        return blend(prior, (double) exactly / atLeast, weight);
    }

    /**
     * Records one ground arrival and whether the target jumped again from it. Counted per arrival and not per tick
     * because {@link #jumpChance()} cannot say "hopping now": a hopper's arrival spans several ground ticks with the
     * jump on the first only, and its lifetime counts stay low after a spell of strafing on the ground.
     */
    public void landed(boolean jumped) {
        hopStreak = jumped ? hopStreak + 1 : 0;
    }

    /**
     * Whether the target jumped on each of its last {@link #HOP_STREAK} ground arrivals, i.e. it bunny-hops: one jump
     * and then walking on resets it.
     */
    public boolean hopping() {
        return hopStreak >= HOP_STREAK;
    }

    /** Chance of a jump on a tick spent on the ground. */
    public double jumpChance() {
        return rate(PRIOR_JUMP, jumps, groundTicks);
    }

    /**
     * Chance of letting every key go on the next tick, given the target has walked {@code walkedFor} ticks. Learned
     * like {@link #switchChance(int)}: walks that ended at exactly this length over walks that lasted at least this
     * long. A stop-go walker stops after its usual walk, not at any tick alike, so a constant rate aims at a stop that
     * is not due yet right after a start and too late near the end of a walk. The prior falls with the walk as the
     * switch prior falls with the hold: a target that has walked longer than any walk seen (or that has never
     * stopped) is likelier a runner than a walker about to stop, and a flat rate there would lean the aim towards a
     * stop that a chasing or fleeing player never makes.
     */
    public double stopChance(int walkedFor) {
        return hazard(walks, walkedFor, PRIOR_WALK);
    }

    /**
     * Chance of pressing keys again on the next tick, given the target has stood {@code stoodFor} ticks after having
     * moved: a stop-go walker that stands walks off after its usual stand, which a plain "stays still" future would
     * miss. Learned like {@link #stopChance(int)}, with a prior that falls with the stand for the same reason.
     */
    public double startChance(int stoodFor) {
        return hazard(stands, stoodFor, PRIOR_STAND);
    }

    /**
     * Survival hazard over ended runs at {@code length}, blended with the prior 1/({@code priorScale} + length) as in
     * {@link #switchChance(int)}. Every ended run is an event (walks end in a stop, stands in a start), so none is
     * censored.
     */
    private double hazard(Deque<Integer> runs, int length, double priorScale) {
        double prior = 1 / (priorScale + length);
        int atLeast = 0;
        int exactly = 0;
        for (int run : runs) {
            if (run >= length) atLeast++;
            if (run == length) exactly++;
        }
        if (atLeast == 0) return prior;
        return blend(prior, (double) exactly / atLeast, trust * atLeast / (atLeast + HAZARD_HALF));
    }

    private static void keep(Deque<Integer> runs, int length) {
        runs.addLast(length);
        if (runs.size() > MAX_RUNS) runs.removeFirst();
    }

    private double rate(double prior, int hits, int seen) {
        if (seen == 0) return prior;
        return blend(prior, (double) hits / seen, trust * seen / (seen + RATE_HALF));
    }

    private static double blend(double prior, double learned, double weight) {
        return prior * (1 - weight) + learned * weight;
    }
}
