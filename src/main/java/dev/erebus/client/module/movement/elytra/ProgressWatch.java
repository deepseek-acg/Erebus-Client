package dev.erebus.client.module.movement.elytra;

/**
 * Notices a flight that has stopped getting anywhere: tracks how close to the end it has come and how long ago it
 * last got closer. Only the time actually spent flying the route counts, so walking to a path's start, taking off, or
 * sitting in a screen can't use up its patience.
 *
 * <p>No Minecraft types, so the rule can be tested on its own.
 */
public final class ProgressWatch {
    private final double minGain;
    private final int patience;
    private double best = Double.MAX_VALUE;
    private int lastGain;
    private int tick;

    /**
     * @param minGain  how much closer (in blocks) counts as getting somewhere
     * @param patience how many ticks without that much progress make a flight stuck
     */
    public ProgressWatch(double minGain, int patience) {
        this.minGain = Math.max(0, minGain);
        this.patience = Math.max(1, patience);
    }

    /** Advances the clock by one tick. */
    public void tick() {
        tick++;
    }

    /** Starts over: a new route, a new lap, or the moment a glide begins. */
    public void reset() {
        best = Double.MAX_VALUE;
        lastGain = tick;
    }

    /**
     * Records the distance left after a tick of flying the route. False while it is still making progress; true when
     * it has gone {@code patience} ticks without getting {@code minGain} closer.
     */
    public boolean stuck(double remaining) {
        if (remaining < best - minGain) {
            best = remaining;
            lastGain = tick;
            return false;
        }
        return tick - lastGain >= patience;
    }
}
