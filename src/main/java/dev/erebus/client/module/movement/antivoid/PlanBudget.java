package dev.erebus.client.module.movement.antivoid;

import java.util.function.LongSupplier;

/**
 * The time all planning of one tick shares, counted from when it was made. Whoever has work that can wait for the next
 * tick asks first whether it is {@link #spent}; what a tick can't do without is done either way, and counts as well.
 */
public final class PlanBudget {
    private final LongSupplier clock;
    private final long start, nanos;

    public PlanBudget(long nanos) {
        this(System::nanoTime, nanos);
    }

    /** One that goes by a clock of your own, in nanoseconds. */
    PlanBudget(LongSupplier clock, long nanos) {
        this(clock, clock.getAsLong(), nanos);
    }

    private PlanBudget(LongSupplier clock, long start, long nanos) {
        this.clock = clock;
        this.start = start;
        this.nanos = nanos;
    }

    /** The first part of this budget: what is left of it by then is for something else. */
    PlanBudget part(double share) {
        return new PlanBudget(clock, start, (long) (nanos * share));
    }

    boolean spent() {
        return used() >= nanos;
    }

    /** Nanoseconds since the planning began. */
    public long used() {
        return clock.getAsLong() - start;
    }
}
