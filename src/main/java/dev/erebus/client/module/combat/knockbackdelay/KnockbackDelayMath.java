package dev.erebus.client.module.combat.knockbackdelay;

/**
 * Pure rules for KnockbackDelay. The Vape docs name Chance, Air Delay, Ground Delay and Water Check but do not give
 * the target geometry, cooldown, attack window, grounded tick count or slider bounds. The 90-degree field of view (a
 * 45-degree half-angle), the 5-block range and the 475 ms minimum gap between delayed knockbacks follow Vape's reference
 * behavior; the eye-to-box distance, the 1000 ms attack window, the 3 grounded ticks and the 0..10000 ms bounds are
 * Erebus choices.
 */
public final class KnockbackDelayMath {
    /** Consecutive grounded ticks needed before Ground Delay applies instead of Air Delay. */
    public static final int GROUNDED_TICKS = 3;
    /** Half-angle of the target field of view, in degrees (half of Vape's 90-degree FOV). */
    public static final double CROSSHAIR_CONE_DEGREES = 45.0;
    /** Farthest eye-to-box distance at which a target counts as in range. */
    public static final double CROSSHAIR_RANGE = 5.0;
    /** Hard cap on a selected delay, in milliseconds; the Air Delay and Ground Delay sliders end here. */
    public static final double MAX_DELAY_MS = 10000.0;
    /** Minimum time after a delayed knockback starts before another one may be delayed, in milliseconds. */
    public static final long COOLDOWN_MS = 475L;
    /** {@link #COOLDOWN_MS} in nanoseconds. */
    public static final long COOLDOWN_NANOS = COOLDOWN_MS * 1_000_000L;
    /**
     * Longest time after your attack goes out in which the server's damage event for the target still counts as that
     * hit landing, in milliseconds. The server sends it while it handles the attack, so it arrives about one round trip
     * later; 1000 ms covers pings up to several hundred ms without matching a much later hit.
     */
    public static final long ATTACK_WINDOW_MS = 1000L;
    /** {@link #ATTACK_WINDOW_MS} in nanoseconds. */
    public static final long ATTACK_WINDOW_NANOS = ATTACK_WINDOW_MS * 1_000_000L;

    /**
     * How long a hit target ignores further hits, in milliseconds: vanilla sets 20 ticks of invulnerability on a hit
     * and takes damage (and knockback) again only once 10 of them are left, unless the new hit is stronger.
     */
    public static final double HURT_IMMUNITY_MS = 500.0;
    /** {@link #HURT_IMMUNITY_MS} in nanoseconds. */
    public static final long HURT_IMMUNITY_NANOS = 500_000_000L;
    /** Attack charge ({@code getAttackStrengthScale(0.5)}) above which vanilla counts a hit as fully charged. */
    public static final float FULL_CHARGE = 0.9f;
    /** Squared speed above which a velocity packet counts as knockback rather than a reset to zero. */
    public static final double NON_ZERO_MOTION = 1e-8;
    /** Round trip assumed for {@link #answerPending} when no ping is known. */
    public static final double UNKNOWN_PING_MS = 100.0;
    /** Length of a game tick, in milliseconds. */
    public static final double TICK_MS = 50.0;
    /** Slack on top of the ping for {@link #answerPending}: the answer waits for a server tick, and pings jitter. */
    public static final double ANSWER_SLACK_MS = 100.0;
    /**
     * How far beyond your attack range the server still accepts a hit, in blocks: vanilla checks an attack against
     * the weapon's range plus its hitbox margin plus 3 ({@code ServerGamePacketListenerImpl.handleInteract}).
     */
    public static final double SERVER_REACH_PADDING = 3.0;
    /**
     * Blocks kept short of the server's limit before a hold ends for range: the target's real position is known only
     * from the updates queued so far, which trail it by a server tick and your opponent's own latency.
     */
    public static final double RANGE_SAFETY = 0.5;

    private KnockbackDelayMath() {
    }

    /** Whether the roll passes a percentage chance: 0 never passes and 100 always passes. */
    public static boolean chancePasses(double chancePercent, double random01) {
        if (!(chancePercent > 0)) return false;
        if (chancePercent >= 100) return true;
        return random01 * 100.0 < chancePercent;
    }

    /** Whether the target has been on the ground long enough for Ground Delay. */
    public static boolean groundDelay(int groundedTicks) {
        return groundedTicks >= GROUNDED_TICKS;
    }

    /** Selects Ground Delay or Air Delay for the current grounded streak and clamps it to 0..10000 ms. */
    public static double selectDelayMs(int groundedTicks, double airDelayMs, double groundDelayMs) {
        double selected = groundDelay(groundedTicks) ? groundDelayMs : airDelayMs;
        return clamp(selected, 0, MAX_DELAY_MS);
    }

    /** Whether a velocity packet carries non-zero motion (squared length). */
    public static boolean nonZeroMotion(double lengthSqr) {
        return lengthSqr > NON_ZERO_MOTION;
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

    /**
     * Whether a damage event arriving now can be the landing of your last attack: there is an unused attack and it
     * went out no more than {@link #ATTACK_WINDOW_MS} ago (inclusive).
     */
    public static boolean withinAttackWindow(long nowNanos, long attackedAtNanos, boolean hasAttack) {
        if (!hasAttack) return false;
        long age = nowNanos - attackedAtNanos;
        return age >= 0 && age <= ATTACK_WINDOW_NANOS;
    }

    /**
     * Whether a hit made now probably counts on the server: the target ignores hits for {@link #HURT_IMMUNITY_MS}
     * after one that counted (unless the new one is stronger), so a hit counts when no earlier counted hit is known or
     * the last one was at least that long ago. An estimate from your own attack times; the server's own clock decides.
     */
    public static boolean hitCounts(long nowNanos, long lastCountedNanos, boolean hasCounted) {
        if (!hasCounted) return true;
        return nowNanos - lastCountedNanos >= HURT_IMMUNITY_NANOS;
    }

    /**
     * Whether the server's answer to a hit sent {@code hitAtNanos} may still be on its way: it comes back about one
     * round trip later, so within the ping plus 100 ms of slack. A negative or NaN ping counts as
     * {@link #UNKNOWN_PING_MS}.
     */
    public static boolean answerPending(long nowNanos, long hitAtNanos, double pingMs) {
        double ping = Double.isNaN(pingMs) || pingMs < 0 ? UNKNOWN_PING_MS : pingMs;
        long age = nowNanos - hitAtNanos;
        return age >= 0 && age <= msToNanosUnclamped(ping + ANSWER_SLACK_MS);
    }

    /**
     * Milliseconds until your attack is charged above {@link #FULL_CHARGE}, from the charge now
     * ({@code getAttackStrengthScale(0)}) and the held item's attack delay in ticks
     * ({@code getCurrentItemAttackStrengthDelay()}). Vanilla's attack uses {@code (ticks since the last attack + 0.5) /
     * delay}, so a sword (12.5 ticks) needs 11 ticks after a swing: 550 ms. Zero when already charged.
     */
    public static double msUntilCharged(float chargeNow, float delayTicks) {
        if (!(delayTicks > 0) || chargeNow >= 1f) return 0;
        double ticks = Math.max(0f, chargeNow) * delayTicks;
        double needed = FULL_CHARGE * delayTicks - 0.5 - ticks;
        if (needed < 0) return 0;
        return (Math.floor(needed) + 1) * TICK_MS;
    }

    /**
     * Whether your health has fallen to the floor that ends a hold: the server's latest health for you, read from the
     * queue, is at or below {@code floor}. A floor of zero or less never ends a hold.
     */
    public static boolean atHealthFloor(double health, double floor) {
        return floor > 0 && health <= floor;
    }

    /**
     * Whether this many knockbacks on you waiting in the queue end a hold. Some anticheats flag a client that holds
     * several unconfirmed velocities at once, so a hold ends when the count reaches the limit; a limit below one
     * counts as one.
     */
    public static boolean atKnockbackLimit(int queued, double limit) {
        return queued >= Math.max(1, Math.round(limit));
    }

    /**
     * Whether the target's real position, {@code distance} blocks from your eyes to its box, is too far for the server
     * to accept a hit: beyond the weapon's range ({@code maxRange} plus its {@code hitboxMargin}) plus
     * {@link #SERVER_REACH_PADDING}, less {@link #RANGE_SAFETY}. A NaN distance is never too far.
     */
    public static boolean outOfServerReach(double distance, double maxRange, double hitboxMargin) {
        return distance > maxRange + hitboxMargin + SERVER_REACH_PADDING - RANGE_SAFETY;
    }

    /** Water Check suppresses the module in water or any other liquid. */
    public static boolean waterBlocked(boolean waterCheck, boolean inLiquid) {
        return waterCheck && inLiquid;
    }

    /**
     * Whether a damage event says your hit landed on the target: the damaged entity is the one you attacked and the
     * entity that caused the damage is you. The server sends no damage event for a hit that a shield blocked or that
     * fell inside the target's invulnerability ticks without dealing more damage.
     */
    public static boolean isYourHit(int damagedId, int causeId, int targetId, int yourId) {
        return damagedId == targetId && causeId == yourId && damagedId != yourId;
    }

    /** Milliseconds to nanoseconds, rounded; zero for a negative or NaN value. */
    public static long msToNanos(double ms) {
        if (!(ms > 0)) return 0;
        return Math.round(clamp(ms, 0, MAX_DELAY_MS) * 1_000_000.0);
    }

    private static long msToNanosUnclamped(double ms) {
        return ms > 0 ? Math.round(ms * 1_000_000.0) : 0;
    }

    private static double clamp(double value, double low, double high) {
        if (Double.isNaN(value)) return low;
        return Math.max(low, Math.min(high, value));
    }
}
