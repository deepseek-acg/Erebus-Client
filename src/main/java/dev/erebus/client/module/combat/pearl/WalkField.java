package dev.erebus.client.module.combat.pearl;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * How far there is to walk to someone from any block around them: a pearl that lands two blocks away behind a wall is
 * further from them than one that lands six blocks away with nothing between. Worked out once, from them outwards, with
 * steps of a block up and drops of up to three, so every landing after that is a lookup.
 */
public final class WalkField {
    /** Which blocks can be stood on and not walked through. */
    public interface Blocks {
        boolean solid(int x, int y, int z);
    }

    /** The furthest drop that is walked off without a second thought. */
    private static final int DROP = 3;
    /** How far below someone in the air their landing is looked for. */
    private static final int BELOW = 8;
    /** Blocks looked at before it stops: a whole flat circle of the largest radius asked for, and some stairs. */
    private static final int MOST = 1500;

    private record Cell(int x, int y, int z) {
    }

    private record Step(Cell cell, double walked) {
    }

    private final Map<Cell, Double> walk = new HashMap<>();

    private WalkField() {
    }

    /** The field around someone whose feet are in the block (x, y, z), as far as {@code radius} blocks to each side. */
    public static WalkField around(int x, int y, int z, int radius, Blocks blocks) {
        WalkField f = new WalkField();
        int floor = y;
        while (floor > y - BELOW && !blocks.solid(x, floor - 1, z)) floor--;
        PriorityQueue<Step> next = new PriorityQueue<>(Comparator.comparingDouble(Step::walked));
        next.add(new Step(new Cell(x, floor, z), 0));
        while (!next.isEmpty() && f.walk.size() < MOST) {
            Step at = next.poll();
            if (f.walk.putIfAbsent(at.cell(), at.walked()) != null) continue;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    if (Math.abs(at.cell().x() + dx - x) > radius
                            || Math.abs(at.cell().z() + dz - z) > radius) continue;
                    f.from(at, dx, dz, blocks, next);
                }
            }
        }
        return f;
    }

    /** Adds the blocks beside {@code to} that it can be walked to from. */
    private void from(Step to, int dx, int dz, Blocks b, PriorityQueue<Step> next) {
        Cell c = to.cell();
        int x = c.x() + dx, z = c.z() + dz;
        if (dx != 0 && dz != 0) { // a corner is only cut on the level, with both sides of it open
            if (stands(b, x, c.y(), z) && open(b, x, c.y(), c.z()) && open(b, c.x(), c.y(), z)) {
                next.add(new Step(new Cell(x, c.y(), z), to.walked() + Math.sqrt(2)));
            }
            return;
        }
        for (int up = -1; up <= DROP; up++) {
            int y = c.y() + up;
            if (!stands(b, x, y, z)) continue;
            // the headroom of the way: over the drop, or over the block stepped up from
            boolean clear = true;
            for (int h = 2; h < 2 + up; h++) clear &= !b.solid(c.x(), c.y() + h, c.z());
            if (up < 0) clear = !b.solid(x, y + 2, z);
            if (clear) next.add(new Step(new Cell(x, y, z), to.walked() + 1));
        }
    }

    private static boolean open(Blocks b, int x, int y, int z) {
        return !b.solid(x, y, z) && !b.solid(x, y + 1, z);
    }

    private static boolean stands(Blocks b, int x, int y, int z) {
        return b.solid(x, y - 1, z) && open(b, x, y, z);
    }

    /** The walk from the block with these feet to them, in blocks; infinite when there is no way, or none this near. */
    public double at(int x, int y, int z) {
        Double here = walk.get(new Cell(x, y, z));
        if (here == null) here = walk.get(new Cell(x, y + 1, z)); // on a slab the feet are in the block that holds them
        return here == null ? Double.POSITIVE_INFINITY : here;
    }
}
