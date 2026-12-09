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
        double y = box.minY + h * Mth.clamp(height, 0, 1) + (drift == null ? 0 : drift.y);
        double z = (box.minZ + box.maxZ) / 2 + (drift == null ? 0 : drift.z);
        return new Vec3(
                Mth.clamp(x, box.minX + mx, box.maxX - mx),
                Mth.clamp(y, box.minY + my, box.maxY - my),
                Mth.clamp(z, box.minZ + mx, box.maxZ - mx));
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
        return Math.toDegrees(Math.acos(Mth.clamp(d.dot(p), -1.0, 1.0)));
    }

    /** The box where a target moving {@code velocity} per tick will be in {@code ticks}. */
    public static AABB lead(AABB box, Vec3 velocity, double ticks) {
        if (velocity == null || ticks == 0) return box;
        return box.move(velocity.scale(ticks));
    }

    /**
     * The distance from {@code eye} to the box {@code ticks} from now, with the eye moving at {@code eyeVelocity} and
     * the box at {@code velocity}: the reach the server checks at the click's arrival, not where things are now.
     */
    public static double arrivalDistance(Vec3 eye, Vec3 eyeVelocity, AABB box, Vec3 velocity, double ticks) {
        Vec3 at = eye.add(eyeVelocity.scale(ticks));
        AABB moved = velocity == null || ticks == 0 ? box : box.move(velocity.scale(ticks));
        return Math.sqrt(moved.distanceToSqr(at));
    }

    /** The view from {@code eye} to {@code point}. */
    public static View view(Vec3 eye, Vec3 point) {
        Vec3 d = point.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) Math.toDegrees(-Math.atan2(d.y, Math.hypot(d.x, d.z)));
        return new View(yaw, pitch);
    }

    /** Whether the ray from the eye through {@code point} meets the box (an eye inside it counts). */
    public static boolean hits(AABB box, Vec3 eye, Vec3 point) {
        if (box.contains(eye)) return true;
        return box.clip(eye, point).isPresent();
    }
}
