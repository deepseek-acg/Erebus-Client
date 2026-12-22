package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.movement.ClutchMath;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** A test world of boxes: full-block islands pearls may land on, and parts such as slabs that only stop a fall. */
final class VoidWorld implements PearlPhysics.World, VoidFall.Ground, ClutchMath.Floor {
    private final List<double[]> boxes = new ArrayList<>();
    private final Set<List<Integer>> stand = new HashSet<>();
    private final TreeSet<Integer> levels = new TreeSet<>();
    /** How often the world was asked what a pearl's move hits: what a search costs in the game. */
    int hits;

    /** An island whose top is at y = top, from block x0..x1-1 and z0..z1-1. */
    VoidWorld island(int x0, int x1, int z0, int z1, int top) {
        part(x0, top - 1, z0, x1, top, z1);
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
        return stand.contains(List.of(x, y, z));
    }

    @Override
    public double below(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
        return ClutchMath.shapeTop(boxes, minX, minZ, maxX, maxZ, fromY);
    }
}
