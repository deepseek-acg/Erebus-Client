package dev.erebus.client.module.combat.knockbackdelay;

/**
 * Single-slot hold for the player's own knockback velocity task. Only that one task waits; every other inbound task
 * passes straight through. The release time is fixed when the hold starts. Not thread-safe: client thread only.
 */
public final class InboundHold<T> {
    private T held;
    private boolean holding;
    private long releaseAtNanos;

    public boolean holding() {
        return holding;
    }

    public long releaseAtNanos() {
        return releaseAtNanos;
    }

    public int size() {
        return holding ? 1 : 0;
    }

    public boolean full() {
        return holding;
    }

    /** Holds {@code trigger} until {@code releaseAtNanos}. Fails when a task is already held or the trigger is null. */
    public boolean start(T trigger, long releaseAtNanos) {
        if (holding || trigger == null) return false;
        held = trigger;
        holding = true;
        this.releaseAtNanos = releaseAtNanos;
        return true;
    }

    /**
     * Replaces the held task with a newer one without changing the deadline. Used when a second own knockback
     * arrives during the hold: the newer absolute motion packet must be the one that applies, and it still waits
     * for the original release time. Fails when nothing is held or the trigger is null.
     */
    public boolean replace(T trigger, long releaseAtNanos) {
        if (!holding || trigger == null) return false;
        held = trigger;
        this.releaseAtNanos = releaseAtNanos;
        return true;
    }

    /** Whether the hold is active and its fixed release time has arrived. */
    public boolean due(long nowNanos) {
        return holding && nowNanos - releaseAtNanos >= 0;
    }

    /** Ends the hold and returns the held task, or null when nothing was held. */
    public T take() {
        T out = held;
        held = null;
        holding = false;
        releaseAtNanos = 0;
        return out;
    }

    /** Ends the hold and drops the task without returning it. */
    public void drop() {
        held = null;
        holding = false;
        releaseAtNanos = 0;
    }
}
