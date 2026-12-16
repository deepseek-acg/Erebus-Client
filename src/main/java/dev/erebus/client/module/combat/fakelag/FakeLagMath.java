package dev.erebus.client.module.combat.fakelag;

/**
 * Pure timing rules for FakeLag. The Vape docs state what Dynamic and Repel are for, but not how they calculate a
 * delay, so the thresholds, curve and offset scale here are Erebus choices.
 */
public final class FakeLagMath {
    /** Farthest a target can be and still count as in combat for Dynamic and Repel. */
    public static final double COMBAT_RANGE = 8.0;
    /** Extra distance outside vanilla reach before a target counts as outside it. */
    public static final double REACH_MARGIN = 0.25;
    /** Hard cap on FakeLag's delay, in milliseconds. */
    public static final double MAX_DELAY_MS = 1000.0;
    /** Hard cap on Transmission Offset, in milliseconds. */
    public static final double MAX_OFFSET_MS = 200.0;
    /** Most FakeLag's delay can rise in one client tick, in milliseconds. Keeps packet gaps short. */
    public static final double DELAY_RISE_MS_PER_TICK = 10.0;
    /** Most FakeLag's delay can fall in one client tick, in milliseconds. Avoids a burst of old packets. */
    public static final double DELAY_FALL_MS_PER_TICK = 25.0;

    private FakeLagMath() {
    }

    /**
     * Moves a delay one client tick toward a target. The delay rises by at most {@link #DELAY_RISE_MS_PER_TICK} and
     * falls by at most {@link #DELAY_FALL_MS_PER_TICK} per tick, so a change never stalls or bunches the stream.
     * Both values are clamped to 0..{@link #MAX_DELAY_MS}; a NaN counts as zero.
     */
    public static double slewDelayMs(double currentMs, double targetMs) {
        double current = clamp(currentMs, 0, MAX_DELAY_MS);
        double target = clamp(targetMs, 0, MAX_DELAY_MS);
        double diff = target - current;
        if (diff > DELAY_RISE_MS_PER_TICK) diff = DELAY_RISE_MS_PER_TICK;
        else if (diff < -DELAY_FALL_MS_PER_TICK) diff = -DELAY_FALL_MS_PER_TICK;
        return clamp(current + diff, 0, MAX_DELAY_MS);
    }

    /** Dynamic holds packets only while a target is past reach and still inside combat range. */
    public static boolean dynamicActive(double distance, double reach) {
        if (!(distance > 0) || !(reach >= 0)) return false;
        return distance <= COMBAT_RANGE && distance > reach + REACH_MARGIN;
    }

    /**
     * Repel's base delay: zero at the edge of combat range, rising to the full Delay just outside reach. The scale is
     * linear in distance so a closing opponent is held more strongly the closer they are.
     */
    public static double repelBaseMs(double distance, double reach, double delayMs) {
        double nearest = reach + REACH_MARGIN;
        if (!(distance > nearest) || distance > COMBAT_RANGE) return 0;
        double span = COMBAT_RANGE - nearest;
        if (!(span > 1e-9)) return 0;
        double closeness = (COMBAT_RANGE - distance) / span;
        return clamp(delayMs, 0, MAX_DELAY_MS) * clamp(closeness, 0, 1);
    }

    /**
     * Adds Repel's Transmission Offset as symmetric jitter in milliseconds. Offset 0 returns the base delay exactly.
     * The result is clamped to 0..{@link #MAX_DELAY_MS}.
     */
    public static double withOffset(double baseMs, double offsetMs, double random01) {
        double base = clamp(baseMs, 0, MAX_DELAY_MS);
        if (!(base > 0) || !(offsetMs > 0)) return base;
        double jitter = clamp(offsetMs, 0, MAX_OFFSET_MS) * (2.0 * clamp(random01, 0, 1) - 1.0);
        return clamp(base + jitter, 0, MAX_DELAY_MS);
    }

    /** Milliseconds to nanoseconds, rounded; zero for a negative or NaN value. */
    public static long msToNanos(double ms) {
        if (!(ms > 0)) return 0;
        return Math.round(clamp(ms, 0, MAX_DELAY_MS) * 1_000_000.0);
    }

    static double clamp(double value, double low, double high) {
        if (Double.isNaN(value)) return low;
        return Math.max(low, Math.min(high, value));
    }
}
