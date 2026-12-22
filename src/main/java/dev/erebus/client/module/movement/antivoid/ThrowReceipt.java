package dev.erebus.client.module.movement.antivoid;

/**
 * Tells whether the server took a pearl throw. The game takes the pearl off the stack and starts its cooldown as it
 * sends the click, without waiting for an answer. A server that cancels the click only gives the count back: the pearl
 * is as usable there as before, and the cooldown shown is one the server doesn't have.
 */
public final class ThrowReceipt {
    /** Ticks after which a throw nobody took back is settled, though its pearl was never seen. */
    private static final int SETTLED = 60;

    private int before = -1;
    private int patience;
    private int ticks;
    private boolean taken;

    /**
     * A use click went out.
     *
     * @param pearls   how many pearls there were before it
     * @param patience ticks by which the server's answer must be here
     */
    public void clicked(int pearls, int patience) {
        before = pearls;
        this.patience = patience;
        ticks = 0;
        taken = false;
    }

    /**
     * One tick later: whether the server turns out to have cancelled the throw. True once for each throw: when the
     * count is back where it was, or when it never fell and the answer is overdue.
     *
     * @param pearls   how many pearls there are now
     * @param inFlight a pearl of yours is in the air
     */
    public boolean cancelled(int pearls, boolean inFlight) {
        if (before < 0) return false;
        ticks++;
        if (inFlight || ticks > SETTLED) {
            before = -1;
        } else if (pearls < before) {
            taken = true;
        } else if (taken || ticks > patience) {
            before = -1;
            return true;
        }
        return false;
    }

    /** Whether a throw is still open. */
    public boolean pending() {
        return before >= 0;
    }

    public void clear() {
        before = -1;
    }
}
