package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * A test world of boxes: full-block islands pearls may land on, and parts such as slabs that only stop a fall. A fall
 * meets it block by block, as it does the game's level ({@code AutoClutch.tops}): an island 20 deep is 20 blocks with a
 * top each.
 */
final class VoidWorld implements PearlPhysics.World, VoidFall.Ground, VoidFall.Terrain,
        VoidPearlPlanner.Views {
    private final List<double[]> boxes = new ArrayList<>();
    /** The parts a use click goes to: chests, beds. */
    private final List<double[]> used = new ArrayList<>();
    private final Set<List<Integer>> stand = new HashSet<>();
    private final TreeSet<Integer> levels = new TreeSet<>();
    private final int depth;
    private final Footing footing = new Footing(new Cells());
    /** How often the world was asked what a pearl's move hits: what a search costs in the game. */
    int hits;

    VoidWorld() {
        this(1);
    }

    /** A world whose islands are {@code depth} blocks deep. */
    VoidWorld(int depth) {
        this.depth = depth;
    }

    /** An island whose top is at y = top, from block x0..x1-1 and z0..z1-1. */
    VoidWorld island(int x0, int x1, int z0, int z1, int top) {
        part(x0, top - depth, z0, x1, top, z1);
        levels.add(top - 1);
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) stand.add(List.of(x, top - 1, z));
        }
        return this;
    }

    /** A collision box no pearl throw may aim for: a slab, a stair step, a chest. */
    VoidWorld part(double x0, double y0, double z0, double x1, double y1, double z1) {
        boxes.add(new double[]{x0, y0, z0, x1, y1, z1});
        return this;
    }

    /** A part a use click opens, as a chest. */
    VoidWorld chest(int x, int y, int z) {
        part(x, y, z, x + 1, y + 1, z + 1);
        used.add(boxes.getLast());
        return this;
    }

    /** The block interaction range of a player in survival. */
    private static final double REACH = 4.5;

    @Override
    public VoidPearlPlanner.Sight along(double x, double y, double z, float yaw, float pitch) {
        double[] to = PearlPhysics.look(yaw, pitch);
        double[] first = null;
        double at = 2;
        for (double[] b : boxes) {
            double f = PearlPhysics.segmentBox(x, y, z, to[0] * REACH, to[1] * REACH, to[2] * REACH, b[0], b[1], b[2],
                    b[3], b[4], b[5]);
            if (f < 0 || f >= at) continue;
            at = f;
            first = b;
        }
        return first == null ? VoidPearlPlanner.Sight.CLEAR
                : used.contains(first) ? VoidPearlPlanner.Sight.USED : VoidPearlPlanner.Sight.BLOCK;
    }

    @Override
    public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
        hits++;
        double best = -1;
        for (double[] b : boxes) {
            double f = PearlPhysics.segmentBox(fx, fy, fz, tx - fx, ty - fy, tz - fz, b[0], b[1], b[2], b[3], b[4],
                    b[5]);
            if (f >= 0 && (best < 0 || f < best)) best = f;
        }
        return best;
    }

    @Override
    public boolean water(double x, double y, double z) {
        return false;
    }

    /** Only the heights with ground in them are looked at, as the game skips the empty sections of a chunk. */
    @Override
    public int next(int x, int z, int fromY, int toY) {
        Integer y = levels.floor(fromY);
        while (y != null && y >= toY && !standable(x, y, z)) y = levels.lower(y);
        return y == null || y < toY ? VoidFall.Ground.NONE : y;
    }

    @Override
    public boolean standable(int x, int y, int z) {
        if (!stand.contains(List.of(x, y, z))) return false;
        for (double[] b : boxes) {
            if (b[0] < x + 1 && b[3] > x && b[2] < z + 1 && b[5] > z && b[1] < y + 3 && b[4] > y + 1) return false;
        }
        return true;
    }

    @Override
    public double below(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
        return footing.below(minX, minZ, maxX, maxZ, fromY, toY);
    }

    @Override
    public double slide(int axis, double[] box, double by) {
        return footing.slide(axis, box, by);
    }

    /** The boxes cut up into blocks. */
    private final class Cells implements Footing.Blocks {
        @Override
        public double topAt(int x, int y, int z, double minX, double minZ, double maxX, double maxZ, double fromY) {
            double best = Double.NEGATIVE_INFINITY;
            for (double[] b : boxes) {
                if (b[1] >= y + 1 || b[4] <= y || b[0] >= Math.min(maxX, x + 1) || b[3] <= Math.max(minX, x)
                        || b[2] >= Math.min(maxZ, z + 1) || b[5] <= Math.max(minZ, z)) continue;
                double top = Math.min(b[4], y + 1);
                if (top <= fromY + 1.0E-6) best = Math.max(best, top);
            }
            return best;
        }

        @Override
        public boolean covers(int x, int y, int z, double minX, double minZ, double maxX, double maxZ, double from,
                              double to) {
            for (double[] b : boxes) {
                if (Math.max(b[1], y) < Math.min(to, y + 1) && Math.min(b[4], y + 1) > Math.max(from, y)
                        && b[0] <= minX && b[3] >= maxX && b[2] <= minZ && b[5] >= maxZ) return true;
            }
            return false;
        }

        @Override
        public double slide(int x, int y, int z, int axis, double[] box, double by) {
            int[] at = {x, y, z};
            double left = by;
            for (double[] b : boxes) {
                boolean beside = true;
                for (int a = 0; a < 3; a++) {
                    double lo = Math.max(b[a], at[a]), hi = Math.min(b[a + 3], at[a] + 1);
                    if (hi <= lo) beside = false;
                    else if (a != axis && (hi <= box[a] + 1.0E-7 || lo >= box[a + 3] - 1.0E-7)) beside = false;
                }
                if (!beside) continue;
                double gap = by > 0 ? Math.max(b[axis], at[axis]) - box[axis + 3]
                        : box[axis] - Math.min(b[axis + 3], at[axis] + 1);
                if (gap >= -1.0E-7 && gap < Math.abs(left)) left = Math.signum(by) * Math.max(gap, 0);
            }
            return left;
        }
    }
}
