package dev.erebus.client.bot;

/**
 * Whether our last hit can't be seen on them yet: it takes both pings until their jump comes back to us. Pure, asked
 * every tick.
 */
final class KnockWatch {
    /**
     * Ticks past both pings after which a hit that doesn't show did nothing: they move with it a tick later, and how
     * the server passes that on takes up to two more.
     */
    private static final int GRACE = 3;

    private int hit = Integer.MIN_VALUE;
    private boolean stood, shown;

    /**
     * @param hit      the tick we hit them on
     * @param now      this tick
     * @param onGround whether they were last seen standing
     * @param pings    ours and theirs together, in ticks
     */
    boolean unseen(int hit, int now, boolean onGround, int pings) {
        if (hit != this.hit) {
            this.hit = hit;
            stood = shown = false;
        }
        if (onGround) stood = true;
        else if (stood) shown = true;
        return !shown && now >= hit && now - hit <= pings + GRACE;
    }

    /** In how many ticks from how they are seen now they make the first move with the hit; before 1 for a past one. */
    static int firstMove(int hit, int now, int pings) {
        return hit - now + pings + 2;
    }
}
