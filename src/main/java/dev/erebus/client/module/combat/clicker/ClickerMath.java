package dev.erebus.client.module.combat.clicker;

/**
 * The pure decisions behind Auto Clicker, free of game state so they can be tested: how fast an opponent is closing
 * the gap, the ticks until they come into reach, whether a click may go out now, and when to clear an attack lockout.
 */
public final class ClickerMath {
    private ClickerMath() {
    }

    /**
     * How fast the gap to an opponent is closing, in blocks a tick: their velocity relative to yours along the line from
     * your eyes to them ({@code to} is that line, {@code rel} the relative velocity). Positive when the gap is
     * shrinking, 0 or less when they are not coming any closer.
     */
    public static double closing(double toX, double toY, double toZ, double relX, double relY, double relZ) {
        double len = Math.sqrt(toX * toX + toY * toY + toZ * toZ);
        if (len < 1e-6) return 0; // standing inside them: no direction to close along
        return -(relX * toX + relY * toY + relZ * toZ) / len;
    }

    /**
     * Ticks until a gap of {@code gap} blocks closes at {@code closing} blocks a tick: 0 when they are already inside
     * reach, infinite when they are not closing at all (or NaN, which the caller's window check rejects).
     */
    public static double ticksToClose(double gap, double closing) {
        if (gap <= 0) return 0;
        if (!(closing > 0)) return Double.POSITIVE_INFINITY;
        return gap / closing;
    }

    /** What Auto Clicker should do with the attack key before timing a click. */
    public enum Action {
        /** Not on a block in reach and no lockout: run the rhythm and click when due. */
        CLICK,
        /** Leave the held key to break a block in reach, or let a running break finish. */
        PAUSE,
        /** Let go of the key for one tick so the game clears its post-miss lockout. */
        LIFT
    }

    /**
     * What Auto Clicker should do with the attack key this tick. A block inside reach pauses its clicks, but a pending
     * post-miss lockout is cleared once before a break starts, so the held key starts breaking on the next tick instead
     * of waiting the lockout out. A break already running is never interrupted.
     */
    public static Action action(boolean blockInReach, boolean locked, boolean breakingBlock) {
        if (breakingBlock) return Action.PAUSE;
        if (locked) return Action.LIFT;
        return blockInReach ? Action.PAUSE : Action.CLICK;
    }

    /** The earliest another rhythm click may go out: one click at {@code fastestCps} after the last one, never sooner. */
    public static long earliest(long lastClick, long now, double fastestCps) {
        if (lastClick == 0) return now;
        long gap = (long) (1000.0 / Math.max(1, fastestCps) * 1_000_000L);
        return Math.max(now, lastClick + gap);
    }

    /**
     * Whether a click may go out now. A {@code loaded} click was held for an opponent coming into reach: it goes out the
     * moment the game can attack and the crosshair is on them, whatever the rhythm or the set speed says, so an early
     * or late arrival can never make it wait (the game can only send one attack a tick, which is the 20 CPS ceiling
     * anyway). Otherwise the click has to be on the rhythm, or be the first of a hold ({@code due} 0), and past the
     * floor.
     */
    public static boolean dueNow(boolean loaded, long due, long now, long floor) {
        if (loaded) return true;
        return now >= Math.max(due == 0 ? now : due, floor);
    }
}
