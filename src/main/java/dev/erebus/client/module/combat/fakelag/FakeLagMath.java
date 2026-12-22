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
    /**
     * Most Dynamic's delay can rise in one client tick, in milliseconds. A rise only leaves a longer gap before the
     * next packet (50 ms plus the rise), the way a lag spike does; it never bunches packets. Opponents close the last
     * few blocks in well under a second, so the 10 ms rise of the other modes would barely have started by then:
     * this reaches 400 ms in 8 ticks.
     */
    public static final double DYNAMIC_RISE_MS_PER_TICK = 50.0;
    /** Speed away from the target, in blocks per tick, above which Dynamic stops adding delay. */
    public static final double RETREAT_SPEED = 0.05;

    private FakeLagMath() {
    }

    /**
     * Moves a delay one client tick toward a target. The delay rises by at most {@link #DELAY_RISE_MS_PER_TICK} and
     * falls by at most {@link #DELAY_FALL_MS_PER_TICK} per tick, so a change never stalls or bunches the stream.
     * Both values are clamped to 0..{@link #MAX_DELAY_MS}; a NaN counts as zero.
     */
    public static double slewDelayMs(double currentMs, double targetMs) {
        return slewDelayMs(currentMs, targetMs, DELAY_RISE_MS_PER_TICK);
    }

    /** Like {@link #slewDelayMs(double, double)}, rising by at most {@code riseMsPerTick} instead. */
    public static double slewDelayMs(double currentMs, double targetMs, double riseMsPerTick) {
        double rise = clamp(riseMsPerTick, 0, MAX_DELAY_MS);
        double current = clamp(currentMs, 0, MAX_DELAY_MS);
        double target = clamp(targetMs, 0, MAX_DELAY_MS);
        double diff = target - current;
        if (diff > rise) diff = rise;
        else if (diff < -DELAY_FALL_MS_PER_TICK) diff = -DELAY_FALL_MS_PER_TICK;
        return clamp(current + diff, 0, MAX_DELAY_MS);
    }

    /**
     * Dynamic's delay target for one tick.
     *
     * <ul>
     *   <li>No target in combat range: zero, so the delay drains slowly.</li>
     *   <li>Moving away from a target in range: zero, even inside reach. Lagging then leaves the server with your
     *       older, closer position, which hands them the hit.</li>
     *   <li>Target outside reach and you are not moving away from it: the full Delay. Lag only helps while you close
     *       in: the opponent sees you where you were, farther away.</li>
     *   <li>Target in reach: with {@code holdInReach} the delay stays where it is, so the opponent still sees you out
     *       of reach until your attack releases the queue; without it the delay drains as before.</li>
     * </ul>
     *
     * @param distance eye-to-box distance to the nearest target, or a negative value for none; zero (your eye
     *                 inside its box) counts as in reach
     * @param closingSpeed your speed toward the target in blocks per tick (negative while moving away)
     */
    public static double dynamicTargetMs(double distance, double reach, double closingSpeed, double currentMs,
                                         double delayMs, boolean holdInReach) {
        if (!(distance >= 0) || distance > COMBAT_RANGE || !(reach >= 0)) return 0;
        if (closingSpeed < -RETREAT_SPEED) return 0;
        if (distance <= reach + REACH_MARGIN) return holdInReach ? clamp(currentMs, 0, MAX_DELAY_MS) : 0;
        return clamp(delayMs, 0, MAX_DELAY_MS);
    }

    /**
     * Your horizontal speed toward a target, in blocks per tick: the part of your velocity ({@code vx}, {@code vz})
     * along the direction to it ({@code dx}, {@code dz}). Negative while you move away; zero when on top of it.
     */
    public static double closingSpeed(double dx, double dz, double vx, double vz) {
        double length = Math.sqrt(dx * dx + dz * dz);
        if (!(length > 1e-6)) return 0;
        double speed = (vx * dx + vz * dz) / length;
        return Double.isFinite(speed) ? speed : 0;
    }

    /**
     * Repel's base delay: zero at the edge of combat range, rising to the full Delay just outside reach. The scale is
     * linear in distance so a closing opponent is held more strongly the closer they are.
     */
    public static double repelBaseMs(double distance, double reach, double delayMs) {
        return repelBaseMs(distance, reach, delayMs, 0);
    }

    /**
     * Like {@link #repelBaseMs(double, double, double)}, but zero while you move away from the target: as in Dynamic,
     * the server's older position is the closer one then, so lagging would hand them the hit.
     */
    public static double repelBaseMs(double distance, double reach, double delayMs, double closingSpeed) {
        if (!(reach >= 0)) return 0;
        double nearest = reach + REACH_MARGIN;
        if (!(distance > nearest) || distance > COMBAT_RANGE) return 0;
        if (closingSpeed < -RETREAT_SPEED) return 0;
        double span = COMBAT_RANGE - nearest;
        if (!(span > 1e-9)) return 0;
        double closeness = (COMBAT_RANGE - distance) / span;
        return clamp(delayMs, 0, MAX_DELAY_MS) * clamp(closeness, 0, 1);
    }

    /**
     * Adds Repel's Transmission Offset as symmetric jitter in milliseconds. Offset 0 returns the base delay exactly,
     * and a non-finite roll counts as 0.5 (no jitter). The result is clamped to 0..{@link #MAX_DELAY_MS}.
     */
    public static double withOffset(double baseMs, double offsetMs, double random01) {
        double base = clamp(baseMs, 0, MAX_DELAY_MS);
        if (!(base > 0) || !(offsetMs > 0)) return base;
        double roll = Double.isFinite(random01) ? clamp(random01, 0, 1) : 0.5;
        double jitter = clamp(offsetMs, 0, MAX_OFFSET_MS) * (2.0 * roll - 1.0);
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

    /**
     * Whether an attack on this target sends Dynamic's queue first. Anyone you can fight counts, invisible or not and
     * hostile or not: {@code FakeLag}'s filter for whom to lag against is about who is worth building a delay for, and
     * a hit on anyone else would wait in the queue it was meant to skip.
     *
     * @param living     a living entity that is still alive (not a crystal or an item frame)
     * @param armorStand an armor stand, which the game counts as living
     * @param offLimits  a player on your side, or one your hit can't hurt (creative, spectator)
     */
    public static boolean attackReleases(boolean living, boolean armorStand, boolean offLimits) {
        return living && !armorStand && !offLimits;
    }
}
