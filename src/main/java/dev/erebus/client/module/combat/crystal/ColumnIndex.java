package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * A search's entities bucketed by block column over one target's grid, so a placement check scans only the entities
 * that can touch that column instead of the whole 10-block snapshot (hundreds of items after a kill).
 *
 * <p>An item goes into every column its box, padded by {@link #PAD}, overlaps, and only if it meets the grid's region
 * at all. The pad covers every box a check can ask about: a crystal column {@code [x, x+1]} and an obsidian cell
 * inflated by the 0.25 margin. So for any base inside the grid, {@link #at} holds every item that can intersect its
 * column or its cell, and the checks give exactly what they give over the full list.
 */
final class ColumnIndex<T> {
    /** Covers the 0.25 obsidian margin with room to spare. */
    static final double PAD = 0.5;

    private final int x0, z0, n, y0, y1;
    private final List<T>[] buckets;
    private final AABB region;

    /**
     * @param x0   the grid's lowest block x
     * @param z0   the grid's lowest block z
     * @param n    the grid's width in blocks (both x and z)
     * @param y0   the lowest base y (its obsidian cell starts there)
     * @param y1   the highest base y (its crystal column ends at y1 + 3)
     * @param box  an item's box
     * @param keep items to index at all (the rest are left out everywhere)
     */
    @SuppressWarnings("unchecked")
    ColumnIndex(int x0, int z0, int n, int y0, int y1, Iterable<? extends T> items, Function<T, AABB> box, Predicate<T> keep) {
        this.x0 = x0;
        this.z0 = z0;
        this.n = n;
        this.y0 = y0;
        this.y1 = y1;
        this.buckets = new List[n * n];
        this.region = new AABB(x0, y0, z0, x0 + n, y1 + 3, z0 + n).inflate(PAD);
        for (T item : items) {
            if (!keep.test(item)) continue;
            AABB b = box.apply(item);
            if (!b.intersects(region)) continue;
            int bx0 = Math.max(0, (int) Math.floor(b.minX - PAD) - x0), bx1 = Math.min(n - 1, (int) Math.floor(b.maxX + PAD) - x0);
            int bz0 = Math.max(0, (int) Math.floor(b.minZ - PAD) - z0), bz1 = Math.min(n - 1, (int) Math.floor(b.maxZ + PAD) - z0);
            for (int bx = bx0; bx <= bx1; bx++) {
                for (int bz = bz0; bz <= bz1; bz++) {
                    int i = bx * n + bz;
                    if (buckets[i] == null) buckets[i] = new ArrayList<>(4);
                    buckets[i].add(item);
                }
            }
        }
    }

    /**
     * The items that can touch the crystal column or the (0.25-inflated) obsidian cell of base (x, y, z): an empty list
     * for an empty column, null when the base is outside the grid (the caller falls back to the full list).
     */
    List<T> at(int x, int y, int z) {
        int bx = x - x0, bz = z - z0;
        if (bx < 0 || bz < 0 || bx >= n || bz >= n || y < y0 || y > y1) return null;
        List<T> l = buckets[bx * n + bz];
        return l == null ? List.of() : l;
    }
}
