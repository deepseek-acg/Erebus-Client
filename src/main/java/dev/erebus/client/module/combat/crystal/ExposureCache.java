package dev.erebus.client.module.combat.crystal;

import dev.erebus.client.util.ExplosionDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-tick memo of {@link ExplosionDamage#exposure}, the vanilla ray grid (45 rays for a standing player), with a count
 * of the rays cast this tick. The spot search keeps under {@link #RAY_BUDGET} with it (design §3.6).
 */
public final class ExposureCache {
    /** Most rays a tick's search may cast before it stops rating more candidates. */
    public static final int RAY_BUDGET = 900;

    private record Key(long cx, long cy, long cz, long bx, long by, long bz, long sx, long sy, long sz, long solid) {
    }

    private final Map<Key, Double> memo = new HashMap<>();
    private int rays;

    /** Start a new tick: the world may have changed, so forget every result. */
    public void newTick() {
        memo.clear();
        rays = 0;
    }

    /**
     * Memoised for this tick by (center, box min and size rounded to 1/16, extraSolid); adds the grid's ray count when
     * computed. {@code extraSolid} is a block treated as solid that isn't placed yet (fresh obsidian), or null.
     */
    public double exposure(Vec3 center, AABB box, @Nullable BlockPos extraSolid) {
        Key k = new Key(q(center.x), q(center.y), q(center.z), q(box.minX), q(box.minY), q(box.minZ),
                q(box.maxX - box.minX), q(box.maxY - box.minY), q(box.maxZ - box.minZ),
                extraSolid == null ? Long.MIN_VALUE : extraSolid.asLong());
        Double hit = memo.get(k);
        if (hit != null) return hit;
        double v = ExplosionDamage.exposure(center, box, extraSolid, null);
        rays += gridPoints(box);
        memo.put(k, v);
        return v;
    }

    /** Rays cast this tick. */
    public int raysThisTick() {
        return rays;
    }

    /**
     * Most rays the search right after a weapon hit may cast: the one search the whole hit crystal rests on, made once
     * per hit, where the cheap bounds rank low spots (whose own base shades the body) far too high. About 7 ms.
     */
    public static final int HIT_RAY_BUDGET = 2000;

    /** Whether this tick's rays reached {@link #RAY_BUDGET}. */
    public boolean overBudget() {
        return overBudget(RAY_BUDGET);
    }

    /** Whether this tick's rays reached {@code budget}. */
    public boolean overBudget(int budget) {
        return rays >= budget;
    }

    /** The number of sample points of the vanilla grid for this box (ServerExplosion.getSeenPercent, MC ServerExplosion.java:78-109). */
    static int gridPoints(AABB box) {
        double sx = 1.0 / ((box.maxX - box.minX) * 2 + 1);
        double sy = 1.0 / ((box.maxY - box.minY) * 2 + 1);
        double sz = 1.0 / ((box.maxZ - box.minZ) * 2 + 1);
        if (sx < 0 || sy < 0 || sz < 0) return 0;
        // the same floating-point loops as the grid itself, so the count matches it exactly
        int nx = 0, ny = 0, nz = 0;
        for (double x = 0; x <= 1; x += sx) nx++;
        for (double y = 0; y <= 1; y += sy) ny++;
        for (double z = 0; z <= 1; z += sz) nz++;
        return nx * ny * nz;
    }

    private static long q(double v) {
        return Math.round(v * 16);
    }
}
