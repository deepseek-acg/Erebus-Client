package dev.erebus.client.module.combat;

/**
 * The timing rules of a smash's swing: when the server has answered one, when a whiff may be tried again, and how long
 * the mace stays out before the old slot goes back. Pure, so the edges can be tested without a game.
 */
public final class MaceTiming {
    /** Swings one fall allows: the first, and one retry when the server never answered it. */
    private static final int MAX_SWINGS = 2;
    /** Ticks of slack on top of the round trip, for the server to act and the answer to come back. */
    private static final int GRACE_SLACK = 6;
    /** A longer ping than this is not worth waiting out; the swing is settled instead. */
    private static final int MAX_PING_TICKS = 30;

    private MaceTiming() {
    }

    /**
     * Ticks to wait for the server's answer before a swing counts as a whiff: a round trip plus a few ticks for the
     * server to act and the packet to come back. The tab list's ping is used uncapped (up to 1.5 seconds), because a
     * slow connection's answer really is that late.
     */
    public static int grace(int pingTicks) {
        return GRACE_SLACK + Math.max(0, Math.min(MAX_PING_TICKS, pingTicks));
    }

    /**
     * Whether the server has answered a swing: the target is gone, their health dropped, or a hurt flash started
     * after the swing. A flash is measured against the one already running at the click, which fades by a point each
     * tick: only a reset to a higher value is this swing's damage. The flash counts even when absorption took every
     * point of health, so a hit that landed is never answered with a second swing.
     */
    public static boolean answered(boolean gone, double healthBefore, double healthNow,
                                   int hurtBefore, int hurtNow, int ticksSince) {
        boolean newFlash = hurtNow > Math.max(0, hurtBefore - Math.max(0, ticksSince));
        return gone || newFlash || healthNow < healthBefore - 1e-4;
    }

    /** Whether an unanswered swing may be followed by one more, after the grace has passed and within the limit. */
    public static boolean mayRetry(boolean answered, int swingsSoFar, int ticksSince, int grace) {
        return !answered && swingsSoFar < MAX_SWINGS && ticksSince > grace;
    }

    /** The wait before the old slot goes back, from the two ends of the range and a roll in [0, 1). */
    public static int swapBack(int low, int high, double roll) {
        int lo = Math.max(1, low), hi = Math.max(lo, high);
        if (lo == hi) return lo;
        int steps = hi - lo + 1;
        return lo + Math.min(steps - 1, (int) Math.floor(Math.max(0, Math.min(1, roll)) * steps));
    }

    /** The fewest and most ticks ahead of the hit a turn may start. */
    public static final int MIN_WINDOW = 3;
    public static final int MAX_WINDOW = 12;

    /**
     * How many ticks before a projected smash the turn onto someone should start: long enough to cover {@code degrees}
     * at {@code degreesPerTick} (the turn's real pace, easing included) with two to spare for the smooth start, held
     * between {@link #MIN_WINDOW} and {@link #MAX_WINDOW} so a small turn isn't left to the last tick and a big one
     * doesn't take the camera for most of the fall, plus the reaction ticks when there are any.
     */
    public static int aimWindow(double degrees, double degreesPerTick, int reactionTicks) {
        double pace = degreesPerTick > 0 && Double.isFinite(degreesPerTick) ? degreesPerTick : 1;
        double turn = Double.isFinite(degrees) ? Math.max(0, degrees) : 180;
        int ticks = (int) Math.ceil(turn / pace) + 2;
        return Math.max(MIN_WINDOW, Math.min(MAX_WINDOW, ticks)) + Math.max(0, reactionTicks);
    }
}
