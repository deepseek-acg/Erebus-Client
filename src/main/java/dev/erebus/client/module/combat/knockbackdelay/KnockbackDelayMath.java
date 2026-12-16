package dev.erebus.client.module.combat.knockbackdelay;

/**
 * Pure rules for KnockbackDelay. The Vape docs name Chance, Air Delay, Ground Delay and Water Check but do not give
 * the target geometry, cooldown, grounded tick count or slider bounds. The 90-degree field of view (a 45-degree
 * half-angle), the 5-block range and the 475 ms minimum gap between delayed knockbacks follow Vape's reference
 * behavior; the eye-to-box distance, the 3 grounded ticks and the 0..1000 ms bounds are Erebus choices.
 */
public final class KnockbackDelayMath {
    /** Consecutive grounded ticks needed before Ground Delay applies instead of Air Delay. */
    public static final int GROUNDED_TICKS = 3;
    /** Half-angle of the target field of view, in degrees (half of Vape's 90-degree FOV). */
    public static final double CROSSHAIR_CONE_DEGREES = 45.0;
    /** Farthest eye-to-box distance at which a target counts as in range. */
    public static final double CROSSHAIR_RANGE = 5.0;
    /** Hard cap on a selected delay, in milliseconds. */
    public static final double MAX_DELAY_MS = 1000.0;
    /** Smallest squared motion length that counts as real knockback rather than a zeroed packet. */
    public static final double NON_ZERO_MOTION = 1e-8;
    /** Minimum time after a delayed knockback starts before another one may be delayed, in milliseconds. */
    public static final long COOLDOWN_MS = 475L;
    /** {@link #COOLDOWN_MS} in nanoseconds. */
    public static final long COOLDOWN_NANOS = COOLDOWN_MS * 1_000_000L;

    private KnockbackDelayMath() {
    }

    /** Whether the roll passes a percentage chance: 0 never passes and 100 always passes. */
    public static boolean chancePasses(double chancePercent, double random01) {
        if (!(chancePercent > 0)) return false;
        if (chancePercent >= 100) return true;
        return random01 * 100.0 < chancePercent;
    }

    /** Whether the player has been on the ground long enough for Ground Delay. */
    public static boolean groundDelay(int groundedTicks) {
        return groundedTicks >= GROUNDED_TICKS;
    }

    /** Selects Ground Delay or Air Delay for the current grounded streak and clamps it to 0..1000 ms. */
    public static double selectDelayMs(int groundedTicks, double airDelayMs, double groundDelayMs) {
        double selected = groundDelay(groundedTicks) ? groundDelayMs : airDelayMs;
        return clamp(selected, 0, MAX_DELAY_MS);
    }

    /** Whether an angle and distance put a target inside the field of view and range. */
    public static boolean nearCrosshair(double angleDegrees, double distance) {
        return angleDegrees >= 0 && angleDegrees <= CROSSHAIR_CONE_DEGREES
                && distance >= 0 && distance <= CROSSHAIR_RANGE;
    }

    /**
     * Whether a new knockback may start a hold. Like Vape's guard, a knockback within 475 ms of the previous delayed
     * knockback passes through immediately; the gap must be strictly greater than 475 ms.
     */
    public static boolean cooldownElapsed(long nowNanos, long lastDelayedAtNanos, boolean hasDelayed) {
        if (!hasDelayed) return true;
        return nowNanos - lastDelayedAtNanos > COOLDOWN_NANOS;
    }

    /** Water Check suppresses the module in water or any other liquid. */
    public static boolean waterBlocked(boolean waterCheck, boolean inLiquid) {
        return waterCheck && inLiquid;
    }

    /** Whether a velocity packet carries non-zero motion. */
    public static boolean nonZeroMotion(double lengthSqr) {
        return lengthSqr > NON_ZERO_MOTION;
    }

    /** Milliseconds to nanoseconds, rounded; zero for a negative or NaN value. */
    public static long msToNanos(double ms) {
        if (!(ms > 0)) return 0;
        return Math.round(clamp(ms, 0, MAX_DELAY_MS) * 1_000_000.0);
    }

    private static double clamp(double value, double low, double high) {
        if (Double.isNaN(value)) return low;
        return Math.max(low, Math.min(high, value));
    }
}
