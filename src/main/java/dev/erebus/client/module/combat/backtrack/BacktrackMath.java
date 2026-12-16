package dev.erebus.client.module.combat.backtrack;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pure timing and geometry for Backtrack: how long an update is held, when it is due, and whether a ray from the
 * player's eyes reaches a target's box.
 */
public final class BacktrackMath {
    /** Longest a target update may stay held, in milliseconds, so one target's feedback stream stays short. */
    public static final double MAX_HOLD_MS = 300.0;
    /** Box shrink per side used by the conservative held-hit test, in blocks. */
    public static final double HIT_BOX_MARGIN = 0.02;

    private BacktrackMath() {
    }

    /** Clamps a requested hold or delay to the safe window, in milliseconds. */
    public static double clampHoldMs(double ms) {
        if (!(ms > 0)) return 0;
        return Math.min(ms, MAX_HOLD_MS);
    }

    /**
     * Delay for Ping-Adaptive mode, in milliseconds. Half the round trip is one-way latency the view already has, so a
     * higher ping leaves less artificial hold to add. The bounds are normalized, so a Min delay above Max delay still
     * gives a value between them. An unknown ping (-1 or NaN) uses the high bound.
     */
    public static double adaptiveDelayMs(double pingMs, double minMs, double maxMs) {
        double low = Math.max(0, Math.min(minMs, maxMs));
        double high = Math.max(0, Math.max(minMs, maxMs));
        if (Double.isNaN(low) || Double.isNaN(high)) {
            low = 0;
            high = 0;
        }
        if (Double.isNaN(pingMs) || pingMs < 0) return high;
        return Math.max(low, Math.min(high, high - pingMs / 2.0));
    }

    /**
     * Ticks of the target's hurt animation left when a Single-Hit window should start: one per 50 ms of Hold, rounded
     * up. A target cannot take damage or knockback again until its hurt immunity ends, which the client sees as its
     * hurt animation (10 ticks) running out; starting the hold this many ticks earlier means the target is shown about
     * Hold milliseconds in the past at the moment a follow-up hit can count.
     */
    public static int singleHitLeadTicks(double holdMs) {
        if (!(holdMs > 0)) return 0;
        return (int) Math.ceil(Math.min(holdMs, MAX_HOLD_MS) / 50.0);
    }

    /**
     * Whether an armed Single-Hit window should start now. While the target's hurt animation has more than
     * {@code leadTicks} left it is still immune: wait. Otherwise start, unless no hurt has been seen since the attack
     * and the server's answer (the damage event that starts the animation) may still be on its way.
     */
    public static boolean singleHitReady(int hurtTime, int leadTicks, boolean sawHurt, long sinceAttackNanos,
                                         long answerWaitNanos) {
        if (hurtTime > leadTicks) return false;
        return sawHurt || sinceAttackNanos >= answerWaitNanos;
    }

    /** Milliseconds to nanoseconds, rounded; zero for a negative or NaN value. */
    public static long msToNanos(double ms) {
        if (!(ms > 0)) return 0;
        double nanos = ms * 1_000_000.0;
        if (nanos >= Long.MAX_VALUE) return Long.MAX_VALUE;
        return Math.round(nanos);
    }

    /** Box for an entity's feet position and current width/height. */
    public static AABB boxAt(double width, double height, Vec3 pos) {
        double half = width / 2.0;
        return new AABB(pos.x - half, pos.y, pos.z - half, pos.x + half, pos.y + height, pos.z + half);
    }

    /** Distance from the eyes to the nearest point of a box. */
    public static double eyeDistance(Vec3 eye, AABB box) {
        return Math.sqrt(Math.max(0, box.distanceToSqr(eye)));
    }

    /** How much closer the real box must be than the shown one before a hold stops helping, in blocks. */
    public static final double CLOSER_EPSILON = 0.01;

    /**
     * Whether the target's real position is closer to {@code eye} than the position on screen. Holding its updates
     * only helps while it moves away (the held, shown position is the nearer one); once the real box is nearer, the
     * old position is the harder one to hit and the hold should end.
     */
    public static boolean realIsCloser(Vec3 eye, double width, double height, Vec3 shownFeet, Vec3 realFeet) {
        double shown = eyeDistance(eye, boxAt(width, height, shownFeet));
        double real = eyeDistance(eye, boxAt(width, height, realFeet));
        return real < shown - CLOSER_EPSILON;
    }

    /** Whether a box is within the configured range of the eyes. */
    public static boolean inRange(Vec3 eye, AABB box, double range) {
        return eyeDistance(eye, box) <= range;
    }

    /**
     * Whether an attack from {@code eye} along unit {@code dir} would land on {@code box}: the look ray must enter the
     * box within {@code reach}, and the nearest blocking block (if any) must not be closer than that entry point.
     *
     * @param reach           maximum hit distance in blocks; a negative value allows no hit
     * @param blockHitDistSqr squared distance from the eyes to the first blocking block hit, or a negative value when
     *                        no block is in the way
     */
    public static boolean hitLands(Vec3 eye, Vec3 dir, AABB box, double reach, double blockHitDistSqr) {
        if (eye == null || dir == null || box == null || !(reach >= 0)) return false;
        double hit = rayBoxDistance(eye, dir, box);
        if (!(hit >= 0) || hit > reach) return false;
        return blockHitDistSqr < 0 || blockHitDistSqr >= hit * hit - 1e-6;
    }

    /**
     * Stricter hit test for a held hit: the look ray must pass inside the box shrunk by {@code margin} on each side,
     * not only touch its edge. Intave grows the server-side box by at least 0.04 blocks, so a hit that passes the
     * shrunk raw box has room for rounding, pose and interpolation differences at the server.
     */
    public static boolean hitLandsSafe(Vec3 eye, Vec3 dir, AABB box, double reach, double blockHitDistSqr,
                                       double margin) {
        if (eye == null || dir == null || box == null || !(reach >= 0) || !(margin >= 0)) return false;
        double sx = Math.min(margin, Math.max(0, (box.maxX - box.minX) * 0.25));
        double sy = Math.min(margin, Math.max(0, (box.maxY - box.minY) * 0.25));
        double sz = Math.min(margin, Math.max(0, (box.maxZ - box.minZ) * 0.25));
        AABB safe = new AABB(box.minX + sx, box.minY + sy, box.minZ + sz,
                box.maxX - sx, box.maxY - sy, box.maxZ - sz);
        return hitLands(eye, dir, safe, reach, blockHitDistSqr);
    }

    /**
     * Distance along a ray from {@code from} to the point where it enters {@code box}, or -1 when it never does. The
     * direction should be a unit vector, so the distance is in blocks. A ray that starts inside the box returns 0.
     */
    public static double rayBoxDistance(Vec3 from, Vec3 dir, AABB box) {
        if (from == null || dir == null || box == null) return -1;
        if (box.contains(from)) return 0;
        double tMin = 0;
        double tMax = Double.POSITIVE_INFINITY;

        if (Math.abs(dir.x) < 1e-12) {
            if (from.x < box.minX || from.x > box.maxX) return -1;
        } else {
            double inv = 1.0 / dir.x;
            double a = (box.minX - from.x) * inv;
            double b = (box.maxX - from.x) * inv;
            if (a > b) {
                double t = a;
                a = b;
                b = t;
            }
            tMin = Math.max(tMin, a);
            tMax = Math.min(tMax, b);
            if (tMin > tMax) return -1;
        }

        if (Math.abs(dir.y) < 1e-12) {
            if (from.y < box.minY || from.y > box.maxY) return -1;
        } else {
            double inv = 1.0 / dir.y;
            double a = (box.minY - from.y) * inv;
            double b = (box.maxY - from.y) * inv;
            if (a > b) {
                double t = a;
                a = b;
                b = t;
            }
            tMin = Math.max(tMin, a);
            tMax = Math.min(tMax, b);
            if (tMin > tMax) return -1;
        }

        if (Math.abs(dir.z) < 1e-12) {
            if (from.z < box.minZ || from.z > box.maxZ) return -1;
        } else {
            double inv = 1.0 / dir.z;
            double a = (box.minZ - from.z) * inv;
            double b = (box.maxZ - from.z) * inv;
            if (a > b) {
                double t = a;
                a = b;
                b = t;
            }
            tMin = Math.max(tMin, a);
            tMax = Math.min(tMax, b);
            if (tMin > tMax) return -1;
        }

        return tMin;
    }
}
