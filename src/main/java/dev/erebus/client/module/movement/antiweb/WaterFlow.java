package dev.erebus.client.module.movement.antiweb;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the water of a bucket runs to and when, by the rules of the game's own flowing water ({@code FlowingFluid},
 * 1.21.11) and with no game state: down first, to the sides only from a source or from where it can't go down, there
 * only towards the nearest drop, one block every {@value #STEP} ticks. A cobweb it runs into breaks.
 */
public final class WaterFlow {
    /** Ticks water takes from one block to the next ({@code WaterFluid.getTickDelay}). */
    public static final int STEP = 5;
    /** How far sideways it looks for a drop ({@code WaterFluid.getSlopeFindDistance}). */
    private static final int SLOPE = 4;
    /** A source and falling water; flowing water has one less with every block. */
    private static final int FULL = 8;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private WaterFlow() {
    }

    /** What the water asks of the world. */
    public interface Grid {
        /** Whether water can run into this block: air, plants, a cobweb, other water. */
        boolean open(int x, int y, int z);
    }

    /** A block position. */
    public record Cell(int x, int y, int z) {
        Cell down() {
            return new Cell(x, y - 1, z);
        }

        Cell side(int[] s) {
            return new Cell(x + s[0], y, z + s[1]);
        }
    }

    private record Water(int amount, boolean falling, int since) {
    }

    /** The blocks water put down at {@code source} gets to within {@code ticks}, each with the tick it is there. */
    public static Map<Cell, Integer> reach(Grid g, Cell source, int ticks) {
        Map<Cell, Water> water = new HashMap<>();
        water.put(source, new Water(FULL, false, 0));
        for (int now = STEP; now <= ticks; now += STEP) {
            List<Map.Entry<Cell, Water>> before = new ArrayList<>(Map.copyOf(water).entrySet());
            for (Map.Entry<Cell, Water> e : before) spread(g, water, e.getKey(), e.getValue(), source, now);
        }
        Map<Cell, Integer> out = new HashMap<>();
        water.forEach((c, w) -> out.put(c, w.since()));
        return out;
    }

    private static void spread(Grid g, Map<Cell, Water> water, Cell at, Water w, Cell source, int now) {
        Cell below = at.down();
        boolean hole = open(g, below);
        if (hole && !water.containsKey(below)) {
            water.put(below, new Water(FULL, true, now));
            return;
        }
        if (hole && !at.equals(source)) return; // it runs on down there
        int amount = w.falling() ? FULL - 1 : w.amount() - 1;
        if (amount <= 0) return;
        int least = Integer.MAX_VALUE;
        List<Cell> to = new ArrayList<>();
        for (int i = 0; i < SIDES.length; i++) {
            Cell side = at.side(SIDES[i]);
            if (!open(g, side) || side.equals(source)) continue;
            int d = open(g, side.down()) ? 0 : slope(g, side, 1, i ^ 1);
            if (d < least) to.clear();
            if (d > least) continue;
            least = d;
            to.add(side);
        }
        // two that get there on the same tick leave the deeper water
        for (Cell side : to) water.merge(side, new Water(amount, false, now),
                (a, b) -> a.since() == now && b.amount() > a.amount() ? b : a);
    }

    /** Blocks from here to the nearest drop, not going back the way it came; a large number for none near enough. */
    private static int slope(Grid g, Cell at, int dist, int back) {
        int best = 1000;
        for (int i = 0; i < SIDES.length; i++) {
            if (i == back) continue;
            Cell side = at.side(SIDES[i]);
            if (!open(g, side)) continue;
            if (open(g, side.down())) return dist;
            if (dist < SLOPE) best = Math.min(best, slope(g, side, dist + 1, i ^ 1));
        }
        return best;
    }

    private static boolean open(Grid g, Cell c) {
        return g.open(c.x(), c.y(), c.z());
    }
}
