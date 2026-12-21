package dev.erebus.client.module.combat.fireball;

import java.util.Arrays;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pure maths of the fireball deflect: whether a forecast fireball threatens you, the ticks during which a click can
 * reach it, and the view direction that both picks it under the crosshair and sends it back towards its thrower.
 *
 * <p>Angles follow vanilla (yaw 0 looks along +z, positive pitch looks down), so {@link #aim} results are
 * compatible with {@code PearlPhysics.look}.
 */
public final class DeflectMath {
    /** Vanilla's projectile margin: entities are tested with their box grown by this much. */
    private static final double PROJECTILE_MARGIN = 0.3;
    /** Fireball half size 0.5 plus its pick radius 1.0: the crosshair finds it inside this box. */
    private static final double PICK_HALF = 1.5;
    /** Lowest elevation (30 degrees below the horizon) a return direction may have before it is lifted. */
    private static final double MIN_ELEVATION_Y = -0.5;
    private static final int BISECT_STEPS = 20;
    private static final double EPS = 1e-9;

    private DeflectMath() {
    }

    /** First block the forecast path runs into, within the forecast horizon. */
    public record BlockHit(int tick, Vec3 point) {
    }

    /** A fireball that will hurt: the tick and place of impact, and whether it hits you itself. */
    public record Threat(int impactTick, Vec3 impact, boolean direct) {
    }

    /** Ticks (inclusive) during which the fireball can be picked from the eye within reach. */
    public record Window(int first, int last) {
    }

    /**
     * Decides whether the path threatens {@code you}. Direct when the swept fireball meets {@code you} (grown by the
     * projectile margin) no later than the block hit. Otherwise a threat only when the block hit lies within
     * {@code dangerRadius} of your centre on every axis (the BedWars1058 knockback box), else null.
     *
     * <p>Leading segments that start inside the grown box while moving away from its centre are skipped: a fireball
     * just thrown from your own eye overlaps you but is leaving, so it is not a hit.
     */
    public static Threat threat(Vec3[] path, AABB you, BlockHit firstBlockHit, double dangerRadius) {
        AABB swept = you.inflate(PROJECTILE_MARGIN + 0.5); // where the fireball cube touches the grown box
        Vec3 centre = you.getCenter();
        int start = 0;
        while (start + 1 < path.length && swept.contains(path[start])
                && path[start + 1].distanceToSqr(centre) > path[start].distanceToSqr(centre)) {
            start++;
        }
        Vec3[] rest = start == 0 ? path : Arrays.copyOfRange(path, start, path.length);
        double[] hit = FireballFlight.sweep(rest, you.inflate(PROJECTILE_MARGIN));
        if (hit != null) {
            // Contact happens during segment i, that is on tick i + 1, unless it already overlaps at its start.
            int tick = start + (int) hit[0] + (hit[1] > 0 ? 1 : 0);
            // A tie goes to direct: standing against the wall you are hit and blown up on the same tick.
            if (firstBlockHit == null || tick <= firstBlockHit.tick()) {
                Vec3 at = rest[(int) hit[0]].lerp(rest[(int) hit[0] + 1], hit[1]);
                return new Threat(tick, at, true);
            }
        }
        if (firstBlockHit != null) {
            Vec3 p = firstBlockHit.point();
            if (Math.abs(p.x - centre.x) <= dangerRadius && Math.abs(p.y - centre.y) <= dangerRadius
                    && Math.abs(p.z - centre.z) <= dangerRadius) {
                return new Threat(firstBlockHit.tick(), p, false);
            }
        }
        return null;
    }

    /**
     * First and last tick (index into {@code path}, at most {@code untilTick}) at which the fireball's pick box has
     * a point within {@code reach} of {@code eye}; null when it never does.
     */
    public static Window reachWindow(Vec3[] path, Vec3 eye, double reach, int untilTick) {
        int first = -1, last = -1;
        int end = Math.min(untilTick, path.length - 1);
        for (int t = 0; t <= end; t++) {
            if (distanceToBox(eye, path[t]) <= reach) {
                if (first < 0) first = t;
                last = t;
            }
        }
        return first < 0 ? null : new Window(first, last);
    }

    /**
     * View (yaw, pitch in degrees) closest to {@code desiredDir} whose ray from {@code eye} enters the pick box
     * around {@code fireballAt} within {@code reach}. A direction that already does is returned as is; otherwise
     * {@code desiredDir} is turned towards the box point nearest the eye only as far as needed (bisection on a slerp).
     */
    public static float[] aim(Vec3 eye, Vec3 fireballAt, Vec3 desiredDir, double reach) {
        Vec3 want = desiredDir.normalize();
        // The box point nearest the eye: the ray to the centre may enter the box only beyond reach at the edge of it.
        Vec3 nearest = new Vec3(
                Math.max(fireballAt.x - PICK_HALF, Math.min(fireballAt.x + PICK_HALF, eye.x)),
                Math.max(fireballAt.y - PICK_HALF, Math.min(fireballAt.y + PICK_HALF, eye.y)),
                Math.max(fireballAt.z - PICK_HALF, Math.min(fireballAt.z + PICK_HALF, eye.z)));
        Vec3 toNearest = nearest.subtract(eye);
        if (rayEnters(eye, want, fireballAt, reach) || toNearest.lengthSqr() < EPS) return angles(want);
        Vec3 nearestDir = toNearest.normalize();
        double lo = 0, hi = 1;
        for (int i = 0; i < BISECT_STEPS; i++) {
            double mid = (lo + hi) / 2;
            if (rayEnters(eye, slerp(want, nearestDir, mid), fireballAt, reach)) hi = mid;
            else lo = mid;
        }
        return angles(slerp(want, nearestDir, hi));
    }

    /**
     * Direction to send the fireball: at the thrower's eye when known, else back along its incoming path, else
     * straight up and away (straight up: a fireball with no motion has no heading to go away along). A direction more
     * than 30 degrees below the horizon would hit the ground in front of you, so it is lifted to 30 degrees below,
     * keeping its heading.
     */
    public static Vec3 desiredDirection(Vec3 fireballAt, Vec3 incomingVel, Vec3 throwerEye) {
        Vec3 d = null;
        if (throwerEye != null && throwerEye.subtract(fireballAt).lengthSqr() > EPS) {
            d = throwerEye.subtract(fireballAt).normalize();
        } else if (incomingVel != null && incomingVel.lengthSqr() > EPS) {
            d = incomingVel.normalize().scale(-1);
        }
        if (d == null) return new Vec3(0, 1, 0);
        if (d.y < MIN_ELEVATION_Y) {
            double flat = Math.sqrt(d.x * d.x + d.z * d.z);
            double scale = Math.sqrt(1 - MIN_ELEVATION_Y * MIN_ELEVATION_Y);
            // Straight down has no heading of its own: borrow the incoming one, else any.
            double hx = flat > EPS ? d.x / flat : 0, hz = flat > EPS ? d.z / flat : 1;
            if (flat <= EPS && incomingVel != null && incomingVel.horizontalDistanceSqr() > EPS) {
                double f = Math.sqrt(incomingVel.horizontalDistanceSqr());
                hx = -incomingVel.x / f;
                hz = -incomingVel.z / f;
            }
            d = new Vec3(hx * scale, MIN_ELEVATION_Y, hz * scale);
        }
        return d;
    }

    /** True on the last tick the fireball is within reach: the click cannot wait any longer. */
    public static boolean mustHitNow(Window w, int tick) {
        return tick >= w.last();
    }

    /** Index of the threat that lands first (ties: a direct one first), -1 when there is none. */
    public static int mostUrgent(List<Threat> threats) {
        int best = -1;
        for (int i = 0; i < threats.size(); i++) {
            Threat t = threats.get(i);
            if (best < 0) {
                best = i;
                continue;
            }
            Threat b = threats.get(best);
            if (t.impactTick() < b.impactTick() || (t.impactTick() == b.impactTick() && t.direct() && !b.direct())) {
                best = i;
            }
        }
        return best;
    }

    private static double distanceToBox(Vec3 p, Vec3 centre) {
        double dx = Math.max(0, Math.abs(p.x - centre.x) - PICK_HALF);
        double dy = Math.max(0, Math.abs(p.y - centre.y) - PICK_HALF);
        double dz = Math.max(0, Math.abs(p.z - centre.z) - PICK_HALF);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Slab test of the ray {@code eye + t * dir} against the pick box: enters at some t in [0, reach]. */
    private static boolean rayEnters(Vec3 eye, Vec3 dir, Vec3 centre, double reach) {
        double lo = 0, hi = reach;
        double[] o = {eye.x, eye.y, eye.z}, d = {dir.x, dir.y, dir.z}, c = {centre.x, centre.y, centre.z};
        for (int k = 0; k < 3; k++) {
            double min = c[k] - PICK_HALF, max = c[k] + PICK_HALF;
            if (Math.abs(d[k]) < EPS) {
                if (o[k] < min || o[k] > max) return false;
                continue;
            }
            double t1 = (min - o[k]) / d[k], t2 = (max - o[k]) / d[k];
            lo = Math.max(lo, Math.min(t1, t2));
            hi = Math.min(hi, Math.max(t1, t2));
            if (lo > hi) return false;
        }
        return true;
    }

    /** Spherical interpolation between unit vectors; falls back to a straight blend when they are (anti)parallel. */
    private static Vec3 slerp(Vec3 a, Vec3 b, double t) {
        double dot = Math.max(-1, Math.min(1, a.dot(b)));
        double theta = Math.acos(dot);
        double s = Math.sin(theta);
        if (s < EPS) {
            Vec3 v = a.scale(1 - t).add(b.scale(t));
            return v.lengthSqr() < EPS ? b : v.normalize();
        }
        return a.scale(Math.sin((1 - t) * theta) / s).add(b.scale(Math.sin(t * theta) / s)).normalize();
    }

    private static float[] angles(Vec3 d) {
        double yaw = Math.toDegrees(Math.atan2(-d.x, d.z));
        double pitch = Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, d.y))));
        return new float[]{(float) yaw, (float) pitch};
    }
}
