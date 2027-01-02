package dev.erebus.client.module.combat.blockhit;

/**
 * The small, testable parts of Block Hit: the chance roll, how long a block is held, how far ahead an incoming hit is
 * predicted, and the packet lag. No game state is read here.
 */
public final class BlockHitMath {
    /** Ticks a 1.21 shield needs to come up before it can block. */
    public static final int SHIELD_RAISE_TICKS = 5;

    /** Ticks the shield stays down for your own hit at most; after one that never came, ticks until it may again. */
    public static final int MAKE_WAY_TICKS = 4, MAKE_WAY_PAUSE = 10;

    /** How charged your weapon has to be for the shield to come down: past this a hit does nearly all its damage. */
    private static final double MAKE_WAY_CHARGE = 0.95;

    private BlockHitMath() {
    }

    /** Whether a click with this chance (0-100) passes. {@code random01} is in [0, 1). */
    public static boolean roll(double chancePercent, double random01) {
        double chance = Math.max(0, Math.min(100, chancePercent));
        if (chance <= 0) return false;
        if (chance >= 100) return true;
        double r = Math.max(0, Math.min(0.999999999999, random01));
        return r * 100 < chance;
    }

    /**
     * Ticks a block is held for a hold of {@code ms} milliseconds. At least two ticks, so the server sees the block
     * go up and come down even when the hold is one tick's worth; at most ten.
     */
    public static int holdTicks(double ms) {
        int ticks = (int) Math.ceil(Math.max(0, ms) / 50.0);
        return Math.max(2, Math.min(10, ticks));
    }

    /**
     * Ticks to start blocking before an expected hit: the maximum hurt time plus the round trip when it is counted,
     * rounded up to whole ticks. Zero when neither adds any time.
     */
    public static int predictLeadTicks(double maxHurtMs, double pingMs, boolean includePing) {
        return predictLeadTicks(maxHurtMs, pingMs, includePing, 0);
    }

    /**
     * Like {@link #predictLeadTicks(double, double, boolean)}, with the ticks an item needs to raise before it blocks
     * (5 for a 1.21 shield, 0 for an instant 1.8 sword block).
     */
    public static int predictLeadTicks(double maxHurtMs, double pingMs, boolean includePing, int raiseTicks) {
        double ms = Math.max(0, maxHurtMs) + (includePing ? Math.max(0, pingMs) : 0);
        int ticks = (int) Math.ceil(ms / 50.0) + Math.max(0, raiseTicks);
        return Math.max(0, Math.min(20, ticks));
    }

    /** Nanoseconds for a packet lag of {@code ms} milliseconds, clamped to the setting's 0-500 ms. */
    public static long lagNanos(double ms) {
        long whole = Math.round(Math.max(0, Math.min(500, ms)));
        return whole * 1_000_000L;
    }

    /** Whether a packet lag whose release time is {@code releaseAtNanos} has reached its time at {@code nowNanos}. */
    public static boolean lagDue(long releaseAtNanos, long nowNanos) {
        return nowNanos - releaseAtNanos >= 0;
    }

    /**
     * Whether Predict's raised shield comes down for your own hit: you want to hit, your weapon is charged, and the
     * last time it came down for one is over. An opponent with a sword is about to hit nearly all the time, so without
     * this the shield would never come down and you would never hit back.
     */
    public static boolean makesWay(boolean wantsHit, double charge, int ticks, int nextTry) {
        return wantsHit && charge >= MAKE_WAY_CHARGE && ticks >= nextTry;
    }

    /**
     * Ticks until an attack bar at {@code charge} (0-1) is full, from the item's cooldown in ticks. Used to see an
     * opponent's next hit coming; a full or over-full bar is ready now.
     */
    public static int ticksUntilReady(double charge, double cooldownTicks) {
        double c = Math.max(0, Math.min(1, charge));
        double delay = Math.max(0, cooldownTicks);
        return Math.max(0, Math.min(100, (int) Math.ceil((1 - c) * delay)));
    }

    /** Whether an angle is inside a cone of {@code maxDegrees}. */
    public static boolean facing(double angleDegrees, double maxDegrees) {
        return Double.isFinite(angleDegrees) && angleDegrees <= Math.max(0, maxDegrees);
    }

}
