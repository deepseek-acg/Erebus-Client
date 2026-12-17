package dev.erebus.client.module.combat.silentaura;

import java.util.Locale;

/**
 * Silent Aura's decisions that do not need a game: aim speed, the cone, target scoring, the attack cooldown and its
 * extra delay, the trigger's hover and first-hit waits, the CPS gap, the crit rule and the item-list words. Kept pure
 * so they can be tested without a client.
 */
public final class SilentAuraMath {
    private SilentAuraMath() {
    }

    /** The game's own full-hit gate: above this, a click is a full hit (Player.attack tests f > 0.9). */
    public static final float FULL_HIT = 0.9f;
    /** A click at this charge or more is a sensible early hit; below it the damage is too weak to spend a click. */
    public static final double EARLY_CHARGE = 0.8;
    /** The charge at which the cooldown is treated as complete (the client's bar can be a hair short of 1). */
    public static final double READY_CHARGE = 0.999;

    /**
     * Aim speed 1-10 as a MouseSim speed cap in degrees per second. The default 7 is about 890°/s: quick enough to
     * catch a strafing opponent, slow enough that the turn still reads as a hand rather than a snap.
     */
    public static float aimSpeed(int level) {
        int l = Math.max(1, Math.min(10, level));
        return 120f + 110f * l;
    }

    /** An angle difference in (-180, 180]. */
    public static double wrapDegrees(double degrees) {
        double d = degrees % 360.0;
        if (d >= 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }

    /** The angular distance between two views, in degrees. */
    public static double angleBetween(double yaw1, double pitch1, double yaw2, double pitch2) {
        return Math.hypot(wrapDegrees(yaw2 - yaw1), pitch2 - pitch1);
    }

    /** Whether an angle is inside a full cone of {@code maxAngle} degrees (half of it each side of the view). */
    public static boolean inCone(double angle, double maxAngle) {
        double cone = Math.max(1, Math.min(360, maxAngle));
        // a full circle takes everyone: a target straight behind is 180 degrees away give or take float rounding, and
        // 180.0001 must not fall outside a 360 degree cone
        if (cone >= 360) return true;
        return angle <= cone / 2.0;
    }

    /**
     * A target's score for one Target mode; lower is better. Threat is negated because the most dangerous target is
     * the best one, while Armor and Health prefer the weakest.
     */
    public static double score(String mode, double distance, double yaw, double armor, double threat, double health) {
        return switch (mode) {
            case "Yaw" -> yaw;
            case "Armor" -> armor;
            case "Threat" -> -threat;
            case "Health" -> health;
            default -> distance;
        };
    }

    /** A small bonus for the current target, so two close candidates do not make the aura switch every tick. */
    public static double stickyScore(double score, boolean current, double margin) {
        return current ? score - Math.max(0, margin) : score;
    }

    /** Milliseconds left before the attack bar is full, from its charge and the item's cooldown in ticks. */
    public static double remainingCooldownMs(double charge, double delayTicks) {
        double c = Math.max(0, Math.min(1, charge));
        double ticks = Math.max(1, delayTicks);
        return (1 - c) * ticks * 50.0;
    }

    /**
     * Whether the Trigger mode's Extra delay has passed. A positive delay waits after the bar is full; a negative one
     * lets the click go that many milliseconds before it is full. Zero is ready as soon as the bar is full.
     */
    public static boolean extraDelayReady(double charge, double delayTicks, double extraDelayMs,
                                          long fullSinceNanos, long nowNanos) {
        if (extraDelayMs >= 0) {
            if (charge < READY_CHARGE) return false;
            if (extraDelayMs == 0) return true;
            return fullSinceNanos > 0 && nowNanos - fullSinceNanos >= extraDelayMs * 1_000_000L;
        }
        return remainingCooldownMs(charge, delayTicks) <= -extraDelayMs;
    }

    /** Whether the bar is in the range where Early hit chance may spend a click. */
    public static boolean earlyCharge(double charge) {
        return charge >= EARLY_CHARGE && charge < READY_CHARGE;
    }

    /** Whether a hover that began at {@code hoveredSinceNanos} has lasted the Mouse over delay. */
    public static boolean mouseOverReady(long hoveredSinceNanos, long nowNanos, double delayMs) {
        return hoveredSinceNanos > 0 && nowNanos - hoveredSinceNanos >= Math.max(0, delayMs) * 1_000_000L;
    }

    /** Whether the target has hit you recently enough for Select first hit. */
    public static boolean selectFirstReady(int targetId, int lastHitterId, int ticksSinceHit, int windowTicks) {
        return targetId == lastHitterId && ticksSinceHit >= 0 && ticksSinceHit <= Math.max(0, windowTicks);
    }

    /**
     * One gap between CPS clicks, in nanoseconds. {@code roll} (0..1) picks a speed between the two ends; the gap is
     * never shorter than one click at the high end, so the average stays at or below the set speed.
     */
    public static long cpsGapNanos(double lowCps, double highCps, double roll) {
        double lo = Math.max(1, Math.min(20, lowCps));
        double hi = Math.max(1, Math.min(20, highCps));
        if (lo > hi) {
            double t = lo;
            lo = hi;
            hi = t;
        }
        double r = Math.max(0, Math.min(1, roll));
        double cps = lo + (hi - lo) * r;
        return Math.max(1, Math.round(1_000_000_000.0 / cps));
    }

    /** A rough danger score for Target mode Threat: armor, health, the weapon in hand and a raised shield. */
    public static double threatScore(double armor, double health, double weapon, boolean shield) {
        return Math.max(0, armor) * 0.5 + Math.max(0, health) * 0.25 + Math.max(0, weapon) + (shield ? 2 : 0);
    }

    /**
     * The game's critical-hit rule, with the 1.8 side's missing sprint condition: falling, not climbing, in water,
     * riding, blind or flying. Elytra flight can still crit; creative flight cannot.
     */
    public static boolean crit(boolean onGround, boolean falling, boolean climbing, boolean inWater, boolean sprinting,
                               boolean legacy, boolean passenger, boolean blind, boolean flying) {
        return !onGround && falling && !climbing && !inWater && (!sprinting || legacy)
                && !passenger && !blind && !flying;
    }

    /** Air crits: on the ground always, in the air only when the click would really crit. */
    public static boolean airCritAllowed(boolean airCrits, boolean onGround, boolean critNow) {
        return !airCrits || onGround || critNow;
    }

    /** A Vape-style item-list word, normalised for matching: lower case, no minecraft: prefix, spaces as underscores. */
    public static String normalizeItemToken(String token) {
        if (token == null) return "";
        String t = token.trim().toLowerCase(Locale.ROOT);
        if (t.startsWith("minecraft:")) t = t.substring("minecraft:".length());
        return t.replace(' ', '_');
    }

    /** A mace smash is allowed to bypass the normal cooldown and Extra delay. */
    public static boolean maceBypass(boolean mace, boolean smash) {
        return mace && smash;
    }
}
