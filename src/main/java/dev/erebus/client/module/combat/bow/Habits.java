package dev.erebus.client.module.combat.bow;

import dev.erebus.client.module.combat.bow.InputGuess.Keys;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * What one opponent tends to do with their keys: how long they hold a strafe before reversing, how often they jump
 * when on the ground, how often they let go and stop, and how often they walk off again once stopped. Rates seen so
 * far are blended with fixed priors, so a target seen for the first time is judged on the priors and not on a couple
 * of ticks.
 */
public final class Habits {
    /**
     * Scale of the prior hold, in ticks. The prior hazard is 1/(PRIOR_HOLD + heldFor): a Lomax (mixture of rates)
     * hold, where a key already held a long time is more likely a walk than a strafe about to reverse.
     */
    private static final double PRIOR_HOLD = 10;
    private static final double PRIOR_JUMP = 0.03;
    private static final double PRIOR_STOP = 0.02;
    private static final double PRIOR_START = 0.05;
    /** The longest {@link #medianHold()}: a hold that long means no reversal is expected at all. */
    public static final int NO_REVERSAL = 40;
    /** Ended holds kept; older ones say less about what the target does now. */
    private static final int MAX_HOLDS = 12;
    /** Observations at which a learned rate gets half its full say, for jumps and stops. */
    private static final double RATE_HALF = 15;
    /** Holds at least as long as asked about at which the learned hazard gets half its full say. */
    private static final double HAZARD_HALF = 2;

    /** One ended strafe hold: its length and whether it ended in a reversal (else it was cut short, i.e. censored). */
    private record Hold(int length, boolean reversed) {
    }

    private final Deque<Hold> holds = new ArrayDeque<>();
    private double trust;
    private Keys current = new Keys(0, 0, false, false, false, false);
    private boolean any;
    private int heldFor;
    private int runStrafe;
    private int runLength;
    private int groundTicks;
    private int jumps;
    private int movingTicks;
    private int stops;
    private int stillTicks;
    private int starts;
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
        if (any && (current.forward() != 0 || current.strafe() != 0)) {
            movingTicks++;
            if (!moves) stops++;
        } else if (any && lastMoving != null) {
            // standing before it ever moved says nothing about stop-go: a target may just be idle
            stillTicks++;
            if (moves) starts++;
        }
        if (moves) lastMoving = k;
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
     * Chance the strafe changes on the next tick, given it has been held {@code heldFor} ticks. The prior falls with
     * the hold (0.1 at 0, 0.05 at 10, 0.025 at 30) because opponents differ in rhythm: the longer a key has stayed
     * down, the likelier this one is a slow or non-strafing target, so a constant rate would aim behind a walker.
     * The learned part is a survival estimate: reversals at exactly this length over all holds, reversed or cut
     * short by letting go, that lasted at least this long. Counting a release as a reversal would predict a flip
     * right where a target that walks a fixed time and stops always stops (stops are {@link #stopChance()}).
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

    /** Chance of a jump on a tick spent on the ground. */
    public double jumpChance() {
        return rate(PRIOR_JUMP, jumps, groundTicks);
    }

    /** Chance of letting every key go on a tick that follows one with keys held. */
    public double stopChance() {
        return rate(PRIOR_STOP, stops, movingTicks);
    }

    /**
     * Chance of pressing keys again on a tick that follows one with no keys, once the target has moved at all: a
     * stop-go walker that stands is about to walk off, which a plain "stays still" future would miss.
     */
    public double startChance() {
        return rate(PRIOR_START, starts, stillTicks);
    }

    private double rate(double prior, int hits, int seen) {
        if (seen == 0) return prior;
        return blend(prior, (double) hits / seen, trust * seen / (seen + RATE_HALF));
    }

    private static double blend(double prior, double learned, double weight) {
        return prior * (1 - weight) + learned * weight;
    }
}
