package dev.erebus.client.module.combat;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The geometry of a smash's aim: where in the hitbox to point, how far to lead a moving target, and the view that
 * looks there. Pure, so the arithmetic can be tested without a game.
 *
 * <p>A pitch is negative upwards, the way the player's rotation is measured. The aim point is always inside the
 * hitbox, with a margin from its edges, so a click from the view it produces lands on them and not on the block
 * behind a shoulder.
 */
public final class MaceAim {
    private MaceAim() {
    }

    /** A view, in degrees, the way the player's rotation is measured. */
    public record View(float yaw, float pitch) {
    }

    /**
     * The point to aim at: {@code height} up the box (0 feet, 1 head), moved by {@code drift} (blocks) and kept a
     * little way inside the box, so neither a lead nor a rounding of the view ever puts the point on an edge. The
     * margin is small enough that a big lead still reaches the front of the box: a fast target is met at the edge of
     * what the crosshair can pick, not at the middle where they were.
     */
    public static Vec3 point(AABB box, double height, Vec3 drift) {
        double halfWidth = (box.maxX - box.minX) / 2;
        double h = box.maxY - box.minY;
        double mx = Math.min(0.06, halfWidth * 0.5);
        double my = Math.min(h * 0.2, 0.28);
        double x = (box.minX + box.maxX) / 2 + (drift == null ? 0 : drift.x);
        double y = box.minY + h * Math.clamp(height, 0, 1) + (drift == null ? 0 : drift.y);
        double z = (box.minZ + box.maxZ) / 2 + (drift == null ? 0 : drift.z);
        return new Vec3(
                Math.clamp(x, box.minX + mx, box.maxX - mx),
                Math.clamp(y, box.minY + my, box.maxY - my),
                Math.clamp(z, box.minZ + mx, box.maxZ - mx));
    }

    /**
     * The height up the box nearest the eye, kept a margin inside it. The game's pick reaches a point only if the ray
     * from your eye to that point is within your reach, so a smash from above has to aim at the head and one from
     * below at the feet: the middle of the box is the far side of it from there, and a torso aim can be out of reach
     * while the head is in it.
     */
    public static double heightFor(AABB box, Vec3 eye) {
        double h = box.maxY - box.minY;
        if (h <= 1e-9) return 0.5;
        return Math.clamp((eye.y - box.minY) / h, 0.05, 0.95);
    }

    /**
     * The point on the box nearest the eye, kept a margin inside it: the game's pick reach is measured along the ray
     * to the point it hits, so aiming at the near face of the hitbox reaches a target whose middle is just past the
     * reach. Any part of the box is enough for the attack.
     */
    public static Vec3 nearest(AABB box, Vec3 eye, double height) {
        double mx = Math.min(0.06, (box.maxX - box.minX) / 2);
        double my = Math.min(0.05, (box.maxY - box.minY) / 2);
        double mz = Math.min(0.06, (box.maxZ - box.minZ) / 2);
        return new Vec3(
                Math.clamp(eye.x, box.minX + mx, box.maxX - mx),
                Math.clamp(box.minY + (box.maxY - box.minY) * height, box.minY + my, box.maxY - my),
                Math.clamp(eye.z, box.minZ + mz, box.maxZ - mz));
    }

    /**
     * The point to aim at when the shot is for the next tick: inside both the box the target is in now and the box
     * they will be in. Since {@code next} already holds their step, a lead added on top of it counts that tick twice
     * and lands on the edge of the box, where a target that stops or turns is just outside. This aims at the overlap
     * instead, pulled towards the next box by less as {@code lead} rises, so a stop and a carry-on are both on it.
     * When the two boxes do not overlap (a step wider than the hitbox), the middle of the next box is the best there is.
     */
    public static Vec3 nextPoint(AABB now, AABB next, double height, Vec3 step, double lead) {
        double keep = 0.5 - Math.min(0.25, 0.0625 * Math.max(0, lead));
        Vec3 point = point(next, height, new Vec3(-step.x * keep, 0, -step.z * keep));
        double xMin = Math.max(now.minX, next.minX) + 0.06;
        double xMax = Math.min(now.maxX, next.maxX) - 0.06;
        double yMin = Math.max(now.minY, next.minY) + 0.06;
        double yMax = Math.min(now.maxY, next.maxY) - 0.06;
        double zMin = Math.max(now.minZ, next.minZ) + 0.06;
        double zMax = Math.min(now.maxZ, next.maxZ) - 0.06;
        return new Vec3(
                xMax > xMin ? Math.clamp(point.x, xMin, xMax) : point.x,
                yMax > yMin ? Math.clamp(point.y, yMin, yMax) : point.y,
                zMax > zMin ? Math.clamp(point.z, zMin, zMax) : point.z);
    }

    /**
     * The point to turn onto: the next-tick point, or the near face of the next box when that point is at the edge of
     * the pick's reach. Any part of the hitbox is enough for the attack, and the near face is the shortest ray.
     */
    public static Vec3 aimPoint(AABB now, AABB next, Vec3 eye, Vec3 step, double lead, double reach) {
        double height = heightFor(next, eye);
        Vec3 point = nextPoint(now, next, height, step, lead);
        // At the edge of reach, a target that is standing still gets the near face, where the ray is shortest. A moving
        // one keeps the point inside both boxes: the near face of the next box would be outside the box it stops in.
        return eye.distanceTo(point) > reach - 0.05 && step.lengthSqr() < 1e-4
                ? inward(nearest(next, eye, height), point(next, height, null), eye, reach - 0.03) : point;
    }

    /**
     * {@code edge} moved towards {@code middle} as far as {@code reach} from the eye allows. The nearest point of the
     * box is only a few hundredths inside its edge, and seen from almost straight above, the fraction of a degree a
     * turn leaves alone at the end is that much at three blocks: the crosshair can end up just off a corner. Inside
     * the reach, the point furthest in has the most room either side.
     */
    static Vec3 inward(Vec3 edge, Vec3 middle, Vec3 eye, double reach) {
        if (eye.distanceTo(edge) > reach) return edge; // nothing to spare: the near face it is
        if (eye.distanceTo(middle) <= reach) return middle;
        double lo = 0, hi = 1;
        for (int i = 0; i < 12; i++) {
            double mid = (lo + hi) / 2;
            if (eye.distanceTo(edge.lerp(middle, mid)) <= reach) lo = mid;
            else hi = mid;
        }
        return edge.lerp(middle, lo);
    }

    /**
     * The angle in degrees between {@code look} and the nearest part of the box: 0 when any part of it is under the
     * ray, however small. A target seen edge-on is measured at that edge rather than at its middle, so a box whose
     * middle is outside a field of view still counts while a part of it is inside.
     */
    public static double angleTo(AABB box, Vec3 eye, Vec3 look) {
        if (box.contains(eye)) return 0;
        Vec3 d = look.normalize();
        if (box.clip(eye, eye.add(d.scale(1e4))).isPresent()) return 0; // the ray meets it: nothing to measure
        Vec3[] corners = new Vec3[8];
        for (int i = 0; i < 8; i++) {
            corners[i] = new Vec3((i & 1) == 0 ? box.minX : box.maxX,
                    (i & 2) == 0 ? box.minY : box.maxY,
                    (i & 4) == 0 ? box.minZ : box.maxZ).subtract(eye).normalize();
        }
        // the box seen from the eye is the spherical polygon inside its outline, and the nearest point of a convex
        // set to a point outside it is on that outline: the twelve box edges are its candidates
        double best = 180;
        for (int i = 0; i < 8; i++) {
            for (int j = i + 1; j < 8; j++) {
                if (Integer.bitCount(i ^ j) != 1) continue; // corners one coordinate apart: a box edge
                best = Math.min(best, arc(d, corners[i], corners[j]));
            }
        }
        return best;
    }

    /** The angle from a unit direction to the great-circle arc between two unit directions, or to its nearer end. */
    private static double arc(Vec3 d, Vec3 a, Vec3 b) {
        Vec3 n = a.cross(b);
        double len = n.length();
        if (len < 1e-9) return degrees(d, d.dot(a) >= d.dot(b) ? a : b);
        n = n.scale(1 / len);
        Vec3 q = d.subtract(n.scale(d.dot(n)));
        if (q.lengthSqr() < 1e-12) return degrees(d, d.dot(a) >= d.dot(b) ? a : b);
        q = q.normalize();
        if (n.dot(a.cross(q)) >= 0 && n.dot(q.cross(b)) >= 0) return degrees(d, q);
        return degrees(d, d.dot(a) >= d.dot(b) ? a : b);
    }

    private static double degrees(Vec3 d, Vec3 p) {
        return Math.toDegrees(Math.acos(Math.clamp(d.dot(p), -1.0, 1.0)));
    }

    /** How far below the eyes a box has to start before it counts as under you. */
    static final double BELOW_DROP = 0.25;
    /** How far across, from your feet, a box under you may be and still count. */
    static final double BELOW_RADIUS = 3.0;
    /** The smallest forward share of the flat direction: about 78 degrees either side of the look's yaw. */
    static final double BELOW_FRONT = 0.2;
    /** Closer than this across, a box under you counts whatever way you face. */
    static final double BELOW_UNDER = 0.6;

    /**
     * Whether a box is close under the eyes and not behind the look's yaw: the one case the aim cone always drops,
     * since the cone is measured from a forward look and a target below is past its edge. Directly under you counts
     * whatever way you face; otherwise it has to be in the front half, so this cannot spin the camera round.
     */
    public static boolean below(AABB box, Vec3 eye, float yaw) {
        if (box.maxY >= eye.y - BELOW_DROP) return false;
        double dx = (box.minX + box.maxX) / 2 - eye.x;
        double dz = (box.minZ + box.maxZ) / 2 - eye.z;
        double flat = Math.hypot(dx, dz);
        if (flat > BELOW_RADIUS) return false;
        if (flat < BELOW_UNDER) return true;
        double lx = -Math.sin(Math.toRadians(yaw)), lz = Math.cos(Math.toRadians(yaw));
        return dx * lx + dz * lz > BELOW_FRONT * flat;
    }

    /** The box where a target moving {@code velocity} per tick will be in {@code ticks}. */
    public static AABB lead(AABB box, Vec3 velocity, double ticks) {
        if (velocity == null || ticks == 0) return box;
        return box.move(velocity.scale(ticks));
    }

    /** The view from {@code eye} to {@code point}. */
    public static View view(Vec3 eye, Vec3 point) {
        Vec3 d = point.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) Math.toDegrees(-Math.atan2(d.y, Math.hypot(d.x, d.z)));
        return new View(yaw, pitch);
    }

    /**
     * The view that puts {@code point} on the box under the crosshair with no more turn of the yaw than it takes.
     * Straight over them, straight down is on them whatever the yaw. And when the yaw already there finds them at the
     * new pitch, only the pitch moves: close over them the yaw to their middle flips round with every fraction of a
     * block, and following it would spin the camera while the yaw it has would do.
     *
     * @param drift how you move past them each tick, or null: straight over them but still drifting, the yaw goes to
     * the
     *              side they are about to be on, so a hit a tick or two later is on them as well
     */
    public static View facing(AABB box, Vec3 eye, Vec3 point, float yaw, double reach, Vec3 drift) {
        if (eye.y > box.maxY && eye.x > box.minX + 0.05 && eye.x < box.maxX - 0.05
                && eye.z > box.minZ + 0.05 && eye.z < box.maxZ - 0.05) {
            boolean drifting = drift != null && Math.hypot(drift.x, drift.z) > DRIFTING;
            return new View(drifting ? (float) Math.toDegrees(Math.atan2(drift.x, -drift.z)) : yaw, 89.9f);
        }
        View view = view(eye, point);
        Vec3 along = eye.add(Vec3.directionFromRotation(view.pitch(), yaw).scale(reach + 1));
        return hits(box, eye, along) ? new View(yaw, view.pitch()) : view;
    }

    /**
     * How far the mouse has to go from one view to the other, in degrees. Not the angle between the two directions:
     * looking steeply down at someone who is now just behind you, that angle is small, but the only way there is to
     * turn the yaw all the way round.
     */
    public static double travel(float yaw, float pitch, View to) {
        return Math.hypot(Mth.wrapDegrees(to.yaw() - yaw), to.pitch() - pitch);
    }

    /** Sideways speed past them, in blocks a tick, from which you won't stay over them. */
    private static final double DRIFTING = 0.05;
    /** Flat distance from their middle that still counts as over them: any drift left decides the side. */
    private static final double OVER = 0.6;

    /**
     * Whether you end up over them or on their other side: the flat direction to them from the eye at the hit is more
     * than a quarter turn away from the direction to them now, or there is hardly any left.
     */
    public static boolean crosses(Vec3 eye, AABB box, Vec3 eyeThen, AABB boxThen) {
        double nx = (box.minX + box.maxX) / 2 - eye.x, nz = (box.minZ + box.maxZ) / 2 - eye.z;
        double tx = (boxThen.minX + boxThen.maxX) / 2 - eyeThen.x, tz = (boxThen.minZ + boxThen.maxZ) / 2 - eyeThen.z;
        return nx * tx + nz * tz < 0 || Math.hypot(tx, tz) < OVER;
    }

    /** Whether the ray from the eye through {@code point} meets the box (an eye inside it counts). */
    public static boolean hits(AABB box, Vec3 eye, Vec3 point) {
        if (box.contains(eye)) return true;
        return box.clip(eye, point).isPresent();
    }
}
