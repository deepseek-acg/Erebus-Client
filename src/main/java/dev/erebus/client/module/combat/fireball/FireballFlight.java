package dev.erebus.client.module.combat.fireball;

import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Forecast of a hurting projectile (fireball) from what the client sees of it, as pure math.
 *
 * <p>Per tick the game first sets {@code v = (v + normalize(v) * accel) * inertia}, then moves the projectile by the
 * new {@code v}. Servers change both numbers, so {@link #fit} recovers them from the observed per-tick velocities
 * and falls back to {@link #VANILLA} whenever the data does not describe a plausible fireball. {@link #sweep} finds
 * when the forecast path first touches a box.
 */
public final class FireballFlight {
    /** Fireball width and height, so half of it reaches past the path on every side. */
    private static final double HALF_SIZE = 0.5;
    private static final double EPS = 1e-12;

    /** Per-tick speed-up along the heading and the velocity kept per tick. */
    public record Model(double accel, double inertia) {
    }

    /** Vanilla defaults: acceleration power 0.1, inertia 0.95 (0.8 in water is not modelled). */
    public static final Model VANILLA = new Model(0.1, 0.95);

    private FireballFlight() {
    }

    /**
     * Least-squares fit of {@code v[i+1] = (v[i] + normalize(v[i]) * accel) * inertia} over per-tick velocities,
     * oldest first. With {@code u = normalize(v[i])} this is linear in {@code (inertia, inertia * accel)} on every
     * axis, so the 2x2 normal equations over all axes and samples solve it. Too few samples, a degenerate or
     * non-finite result, inertia outside [0.5, 1.0] or accel outside [0, 0.5] give {@link #VANILLA}.
     */
    public static Model fit(List<Vec3> velocities) {
        if (velocities == null || velocities.size() < 3) return VANILLA;
        double sxx = 0, sxu = 0, suu = 0, sxy = 0, suy = 0;
        for (int i = 0; i + 1 < velocities.size(); i++) {
            Vec3 v = velocities.get(i), next = velocities.get(i + 1);
            if (v.lengthSqr() < EPS) return VANILLA; // no heading to accelerate along
            Vec3 u = v.normalize();
            sxx += v.dot(v);
            sxu += v.dot(u);
            suu += u.dot(u);
            sxy += v.dot(next);
            suy += u.dot(next);
        }
        double det = sxx * suu - sxu * sxu;
        // Constant speed on a straight line makes both regressors the same direction: nothing to separate.
        if (Math.abs(det) < 1e-9 * Math.max(1, sxx * suu)) return VANILLA;
        double inertia = (sxy * suu - suy * sxu) / det;
        double inertiaAccel = (suy * sxx - sxy * sxu) / det;
        if (!Double.isFinite(inertia) || !Double.isFinite(inertiaAccel) || inertia < 0.5 || inertia > 1.0) {
            return VANILLA;
        }
        double accel = inertiaAccel / inertia;
        if (!Double.isFinite(accel) || accel < 0 || accel > 0.5) return VANILLA;
        return new Model(accel, inertia);
    }

    /**
     * Positions after each tick: index 0 is {@code pos}, the array has {@code ticks + 1} entries. Each tick applies
     * the inertia step before the move, as vanilla does.
     */
    public static Vec3[] forecast(Vec3 pos, Vec3 vel, Model m, int ticks) {
        Vec3[] path = new Vec3[ticks + 1];
        path[0] = pos;
        Vec3 v = vel;
        for (int i = 1; i <= ticks; i++) {
            v = v.add(v.normalize().scale(m.accel())).scale(m.inertia());
            pos = pos.add(v);
            path[i] = pos;
        }
        return path;
    }

    /**
     * First contact of the fireball's 1.0 cube, centred on the path, with {@code box}: {@code {tick, fraction}} of
     * the first segment whose swept cube meets it ({@code tick} is the segment's start index, {@code fraction} how
     * far along the segment contact happens), or null. Sweeping a point through the box grown by half the cube
     * is the same test.
     */
    public static double[] sweep(Vec3[] path, AABB box) {
        AABB grown = box.inflate(HALF_SIZE);
        for (int i = 0; i + 1 < path.length; i++) {
            double f = entry(path[i], path[i + 1], grown);
            if (f >= 0) return new double[]{i, f};
        }
        return null;
    }

    /** Slab test: fraction in [0, 1] where the segment first lies inside the box, or -1. */
    private static double entry(Vec3 a, Vec3 b, AABB box) {
        double lo = 0, hi = 1;
        double[] from = {a.x, a.y, a.z}, d = {b.x - a.x, b.y - a.y, b.z - a.z};
        double[] min = {box.minX, box.minY, box.minZ}, max = {box.maxX, box.maxY, box.maxZ};
        for (int k = 0; k < 3; k++) {
            if (Math.abs(d[k]) < EPS) {
                if (from[k] < min[k] || from[k] > max[k]) return -1;
                continue;
            }
            double t1 = (min[k] - from[k]) / d[k], t2 = (max[k] - from[k]) / d[k];
            lo = Math.max(lo, Math.min(t1, t2));
            hi = Math.min(hi, Math.max(t1, t2));
            if (lo > hi) return -1;
        }
        return lo;
    }
}
