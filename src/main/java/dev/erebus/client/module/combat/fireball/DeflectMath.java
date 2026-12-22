package dev.erebus.client.module.combat.fireball;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.IntPredicate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pure maths of the fireball deflect: whether a forecast fireball threatens you (it hits you, its blast reaches you,
 * or it flies past within reach), the ticks during which a click can reach it, and the view direction that both picks
 * it under the crosshair and sends it back towards its thrower.
 *
 * <p>Angles follow vanilla (yaw 0 looks along +z, positive pitch looks down), so {@link #aim} results are
 * compatible with {@code PearlPhysics.look}.
 */
public final class DeflectMath {
    /** Vanilla's projectile margin: entities are tested with their box grown by this much. */
    private static final double PROJECTILE_MARGIN = 0.3;
    /** Fireball half size 0.5 plus its pick radius 1.0: the crosshair finds it inside this box. */
    private static final double PICK_HALF = 1.5;
    /** Half a fireball's height: the game moves and tests it by its feet, the paths here are of its centre. */
    public static final double HALF_SIZE = 0.5;
    /** Lowest elevation (30 degrees below the horizon) a return direction may have before it is lifted. */
    private static final double MIN_ELEVATION_Y = -0.5;
    private static final int BISECT_STEPS = 20;
    /**
     * How far inside the pick box, and short of full reach, the view for a near miss ends. One bent only to the very
     * edge of the box is off it again after a tick of the fireball's flight or a last degree of the turn.
     */
    private static final double AIM_INSET = 0.25;
    /** A view that would burst the fireball beside you is raised in steps of this many degrees, up to the limit. */
    private static final int RAISE_STEP = 3, RAISE_LIMIT = 45;
    private static final double EPS = 1e-9;

    private DeflectMath() {
    }

    /** Where a forecast flight ends: the tick, and the place the game explodes the fireball at (its feet). */
    public record Burst(int tick, Vec3 point) {
    }

    /** What a fireball does to you, the most pressing first. */
    public enum Kind {
        /** It hits you itself. */
        DIRECT,
        /** It bursts on something else, close enough for the blast to push you. */
        BLAST,
        /** It only flies past, coming towards you. */
        PASS
    }

    /**
     * A fireball worth hitting back.
     *
     * @param impactTick the tick it hits or bursts on; for a pass-by the tick of its closest approach
     * @param impact     where it is then
     * @param distance   blocks from your feet to the blast, or from your eye to a pass-by; 0 for a direct hit
     */
    public record Threat(int impactTick, Vec3 impact, Kind kind, double distance) {
        /**
         * The last tick there is any point in hitting it: contact or a burst on tick n means it last exists on tick
         * n - 1, while one that flies past is still there at its closest.
         */
        public int lastHitTick() {
            return kind == Kind.PASS ? impactTick : Math.max(0, impactTick - 1);
        }
    }

    /** Ticks (inclusive) during which the fireball can be picked from the eye within reach. */
    public record Window(int first, int last) {
    }

    /**
     * The direct hit on {@code you}: the swept fireball meets your box (grown by the projectile margin) no later than
     * the block hit. Null when it does not. Other entities in between are not looked at, as they may well have moved
     * by the time it gets there.
     *
     * <p>Leading segments that start inside the grown box while moving away from its centre are skipped: a fireball
     * just thrown from your own eye overlaps you but is leaving, so it is not a hit.
     */
    public static Threat direct(Vec3[] path, AABB you, Burst firstBlockHit) {
        AABB swept = you.inflate(PROJECTILE_MARGIN + HALF_SIZE); // where the fireball cube touches the grown box
        Vec3 centre = you.getCenter();
        int start = 0;
        while (start + 1 < path.length && swept.contains(path[start])
                && path[start + 1].distanceToSqr(centre) > path[start].distanceToSqr(centre)) {
            start++;
        }
        Vec3[] rest = start == 0 ? path : Arrays.copyOfRange(path, start, path.length);
        double[] hit = FireballFlight.sweep(rest, you.inflate(PROJECTILE_MARGIN));
        if (hit == null) return null;
        // Contact happens during segment i, that is on tick i + 1, unless it already overlaps at its start.
        int tick = start + (int) hit[0] + (hit[1] > 0 ? 1 : 0);
        // A tie goes to direct: standing against the wall you are hit and blown up on the same tick.
        if (firstBlockHit != null && tick > firstBlockHit.tick()) return null;
        Vec3 at = rest[(int) hit[0]].lerp(rest[(int) hit[0] + 1], hit[1]);
        return new Threat(tick, at, Kind.DIRECT, 0);
    }

    /**
     * {@link #direct} by the game's own test: a ray along the fireball's feet against your box grown by the projectile
     * margin, 0.6 blocks to the side instead of 1.1. For a fireball of your own side: the wider test is there to be
     * sure of an opponent's, and would send back a teammate's shot past your shoulder.
     */
    public static Threat directExact(Vec3[] path, AABB you, Burst firstBlockHit) {
        Burst b = firstBurst(path, firstBlockHit, List.of(you));
        return b == null || b == firstBlockHit ? null : new Threat(b.tick(), b.point(), Kind.DIRECT, 0);
    }

    /**
     * What a fireball that does not hit you still does: a blast when it bursts within {@code blastReach} of
     * {@code feet} (the game pushes by that distance, less the further away), else a pass-by when it comes closer to
     * {@code eye} and then flies on. Null for one already leaving, or one that bursts too far off before it has passed.
     *
     * @param before     where the fireball was a tick ago, null when that was not seen
     * @param firstBurst the first block or entity it runs into (see {@link #firstBurst}), null for none in the forecast
     */
    public static Threat nearMiss(Vec3[] path, Vec3 before, Vec3 feet, Vec3 eye, Burst firstBurst, double blastReach) {
        if (firstBurst != null) {
            double d = firstBurst.point().distanceTo(feet);
            if (d <= blastReach) return new Threat(firstBurst.tick(), firstBurst.point(), Kind.BLAST, d);
        }
        if (leaving(path, before, eye)) return null;
        int end = firstBurst == null ? path.length - 1 : Math.min(firstBurst.tick() - 1, path.length - 1);
        int closest = 0;
        for (int t = 1; t <= end; t++) {
            if (path[t].distanceToSqr(eye) < path[closest].distanceToSqr(eye)) closest = t;
        }
        double distance = path[closest].distanceTo(eye);
        // still coming closer when it bursts: it never gets past you, and the blast is too far off to matter
        if (firstBurst != null && firstBurst.point().add(0, HALF_SIZE, 0).distanceTo(eye) < distance) return null;
        return new Threat(closest, path[closest], Kind.PASS, distance);
    }

    /**
     * Whether the fireball is on its way out: it gets no closer to {@code eye} from here. On the very tick it is
     * closest it is not leaving yet, which only {@code before} (its place a tick ago, null when not seen) can tell.
     */
    public static boolean leaving(Vec3[] path, Vec3 before, Vec3 eye) {
        double now = path[0].distanceToSqr(eye);
        if (path.length > 1 && path[1].distanceToSqr(eye) < now) return false;
        return before == null || before.distanceToSqr(eye) <= now;
    }

    /**
     * The first thing the flight bursts on: {@code firstBlockHit}, or one of {@code boxes} (the other entities, where
     * they stand now) met before it. As the game does it: a ray along the fireball's feet, against boxes grown by the
     * projectile margin.
     */
    public static Burst firstBurst(Vec3[] path, Burst firstBlockHit, List<AABB> boxes) {
        for (int i = 0; i + 1 < path.length; i++) {
            boolean block = firstBlockHit != null && firstBlockHit.tick() == i + 1;
            Vec3 from = path[i].subtract(0, HALF_SIZE, 0);
            Vec3 to = block ? firstBlockHit.point() : path[i + 1].subtract(0, HALF_SIZE, 0);
            Vec3 nearest = null;
            for (AABB box : boxes) {
                Optional<Vec3> at = box.inflate(PROJECTILE_MARGIN).clip(from, to);
                if (at.isPresent() && (nearest == null || at.get().distanceToSqr(from) < nearest.distanceToSqr(from))) {
                    nearest = at.get();
                }
            }
            if (nearest != null) return new Burst(i + 1, nearest);
            if (block) return firstBlockHit;
        }
        return firstBlockHit;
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
     * The part of {@code w} from the first to the last tick {@code clear} holds on, null when it holds on none: a
     * fireball behind a wall the whole time can't be picked, however near it is.
     */
    public static Window clearTicks(Window w, IntPredicate clear) {
        if (w == null) return null;
        int first = w.first(), last = w.last();
        while (first <= last && !clear.test(first)) first++;
        if (first > last) return null;
        while (!clear.test(last)) last--;
        return new Window(first, last);
    }

    /**
     * View (yaw, pitch in degrees) closest to {@code desiredDir} whose ray from {@code eye} enters the pick box
     * around {@code fireballAt} within {@code reach}. A direction that already does is returned as is; otherwise
     * {@code desiredDir} is turned towards the box point nearest the eye only as far as needed (bisection on a slerp).
     */
    public static float[] aim(Vec3 eye, Vec3 fireballAt, Vec3 desiredDir, double reach) {
        return angles(aimDirection(eye, fireballAt, desiredDir, reach, 0));
    }

    /**
     * The direction to look in for this threat. A direct hit is met on the deflect line, bent only as far as the pick
     * box needs ({@link #aim}). For a near miss being on the fireball in time matters more than the line, so the view
     * goes a little inside the box. A view that would only burst the fireball beside you, into the ground say, is
     * raised as far as that takes, if the box allows it.
     *
     * @param boxAt where the fireball is when the view is used to pick it
     * @param want  the direction to send it in
     * @param from  where the server has it when the hit lands
     * @param safe  whether a fireball sent from that place in that direction bursts far enough from you, or not at all
     */
    public static Vec3 view(Kind kind, Vec3 eye, Vec3 boxAt, Vec3 want, double reach, Vec3 from,
                            BiPredicate<Vec3, Vec3> safe) {
        Vec3 dir = aimDirection(eye, boxAt, want, reach, kind == Kind.DIRECT ? 0 : AIM_INSET);
        if (safe.test(from, dir)) return dir;
        float[] a = angles(dir);
        for (int up = RAISE_STEP; up <= RAISE_LIMIT && a[1] - up >= -90; up += RAISE_STEP) {
            Vec3 raised = direction(a[0], a[1] - up);
            if (rayEntry(eye, raised, boxAt, reach, AIM_INSET) >= 0 && safe.test(from, raised)) return raised;
        }
        return dir;
    }

    /** Whether the crosshair is on the fireball there, looking along {@code dir}. */
    static boolean picks(Vec3 eye, Vec3 dir, Vec3 fireballAt, double reach) {
        return rayEntry(eye, dir, fireballAt, reach, 0) >= 0;
    }

    /** Where a ray along {@code dir} meets the pick box: the eye itself when that is inside the box. */
    public static Vec3 pickPoint(Vec3 eye, Vec3 fireballAt, Vec3 dir, double reach) {
        double t = rayEntry(eye, dir, fireballAt, reach, 0);
        // a ray to the very corner of the box can miss it by rounding: that corner is the point then
        return t < 0 ? nearestInBox(eye, fireballAt, 0) : eye.add(dir.scale(t));
    }

    /** The point of the pick box, made smaller by {@code inset} on every side, nearest to {@code eye}. */
    private static Vec3 nearestInBox(Vec3 eye, Vec3 fireballAt, double inset) {
        double half = PICK_HALF - inset;
        return new Vec3(
                Math.max(fireballAt.x - half, Math.min(fireballAt.x + half, eye.x)),
                Math.max(fireballAt.y - half, Math.min(fireballAt.y + half, eye.y)),
                Math.max(fireballAt.z - half, Math.min(fireballAt.z + half, eye.z)));
    }

    private static Vec3 aimDirection(Vec3 eye, Vec3 fireballAt, Vec3 desiredDir, double reach, double inset) {
        Vec3 want = desiredDir.normalize();
        // The box point nearest the eye: the ray to the centre may enter the box only beyond reach at the edge of it.
        Vec3 toNearest = nearestInBox(eye, fireballAt, inset).subtract(eye);
        if (rayEntry(eye, want, fireballAt, reach, inset) >= 0 || toNearest.lengthSqr() < EPS) return want;
        Vec3 nearestDir = toNearest.normalize();
        // only the edge of the box is in reach yet: no view goes further inside
        if (inset > 0 && rayEntry(eye, nearestDir, fireballAt, reach, inset) < 0) {
            return aimDirection(eye, fireballAt, desiredDir, reach, 0);
        }
        double lo = 0, hi = 1;
        for (int i = 0; i < BISECT_STEPS; i++) {
            double mid = (lo + hi) / 2;
            if (rayEntry(eye, slerp(want, nearestDir, mid), fireballAt, reach, inset) >= 0) hi = mid;
            else lo = mid;
        }
        return slerp(want, nearestDir, hi);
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

    /**
     * Index of the threat to deal with first, -1 when there is none: a direct hit before a blast before a pass-by
     * ({@link Kind}), of blasts the nearer one, as it pushes harder, and then the sooner one.
     */
    public static int mostUrgent(List<Threat> threats) {
        int best = -1;
        for (int i = 0; i < threats.size(); i++) {
            if (best < 0 || moreUrgent(threats.get(i), threats.get(best))) best = i;
        }
        return best;
    }

    private static boolean moreUrgent(Threat a, Threat b) {
        if (a.kind() != b.kind()) return a.kind().compareTo(b.kind()) < 0;
        if (a.kind() == Kind.BLAST && a.distance() != b.distance()) return a.distance() < b.distance();
        return a.impactTick() < b.impactTick();
    }

    private static double distanceToBox(Vec3 p, Vec3 centre) {
        double dx = Math.max(0, Math.abs(p.x - centre.x) - PICK_HALF);
        double dy = Math.max(0, Math.abs(p.y - centre.y) - PICK_HALF);
        double dz = Math.max(0, Math.abs(p.z - centre.z) - PICK_HALF);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Slab test of the ray {@code eye + t * dir} against the pick box: the t in [0, reach] it enters at, or -1. With
     * an {@code inset} the box is that much smaller on every side, and the reach that much shorter.
     */
    private static double rayEntry(Vec3 eye, Vec3 dir, Vec3 centre, double reach, double inset) {
        double lo = 0, hi = reach - inset, half = PICK_HALF - inset;
        double[] o = {eye.x, eye.y, eye.z}, d = {dir.x, dir.y, dir.z}, c = {centre.x, centre.y, centre.z};
        for (int k = 0; k < 3; k++) {
            double min = c[k] - half, max = c[k] + half;
            if (Math.abs(d[k]) < EPS) {
                if (o[k] < min || o[k] > max) return -1;
                continue;
            }
            double t1 = (min - o[k]) / d[k], t2 = (max - o[k]) / d[k];
            lo = Math.max(lo, Math.min(t1, t2));
            hi = Math.min(hi, Math.max(t1, t2));
            if (lo > hi) return -1;
        }
        return lo;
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

    /** The game's look vector: yaw 0 looks along +z, positive pitch looks down. */
    public static Vec3 direction(float yaw, float pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
    }

    /** The view (yaw, pitch in degrees) looking along {@code d}. */
    public static float[] angles(Vec3 d) {
        double yaw = Math.toDegrees(Math.atan2(-d.x, d.z));
        double pitch = Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, d.y))));
        return new float[]{(float) yaw, (float) pitch};
    }
}
