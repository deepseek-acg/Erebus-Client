package dev.erebus.client.module.player;

import java.util.ArrayList;
import java.util.List;

/** The rules behind Auto Burrow, on plain block coordinates {x, y, z}, with no game state in them. */
public final class BurrowRules {
    /** A bed nearer than this sideways is dug down to: no side of you is the way to it. */
    static final double OVER_BED = 1.5;

    private BurrowRules() {
    }

    /**
     * The blocks that would close you in: the ones beside your body at your feet and your head, then those over your
     * head. A body standing across two or four blocks has them all to go round. Corners stay out, as nobody fits
     * through one.
     */
    public static List<int[]> shell(double minX, double minZ, double maxX, double maxZ, int feet) {
        int x0 = (int) Math.floor(minX), x1 = (int) Math.ceil(maxX) - 1;
        int z0 = (int) Math.floor(minZ), z1 = (int) Math.ceil(maxZ) - 1;
        List<int[]> out = new ArrayList<>();
        for (int y = feet; y <= feet + 1; y++) {
            for (int z = z0; z <= z1; z++) {
                out.add(new int[]{x0 - 1, y, z});
                out.add(new int[]{x1 + 1, y, z});
            }
            for (int x = x0; x <= x1; x++) {
                out.add(new int[]{x, y, z0 - 1});
                out.add(new int[]{x, y, z1 + 1});
            }
        }
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) out.add(new int[]{x, feet + 2, z});
        }
        return out;
    }

    /**
     * Whether this block of the shell has to stay open for the tunnel: it is over or under the block you are mining, or
     * on the side of you the bed is on.
     */
    public static boolean tunnel(int[] cell, int[] mined, double px, double pz, double bedX, double bedZ) {
        if (cell[0] == mined[0] && cell[2] == mined[2]) return true;
        double bx = bedX - px, bz = bedZ - pz, bed = Math.hypot(bx, bz);
        if (bed < OVER_BED) return false;
        double cx = cell[0] + 0.5 - px, cz = cell[2] + 0.5 - pz, side = Math.hypot(cx, cz);
        return side > 0.5 && (cx * bx + cz * bz) / (side * bed) > 0.75;
    }

    /** The blocks a straight line from {@code from} to {@code to} goes through, in order. */
    public static List<int[]> line(double[] from, double[] to) {
        double dx = to[0] - from[0], dy = to[1] - from[1], dz = to[2] - from[2];
        int steps = Math.max(1, (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) / 0.05));
        List<int[]> out = new ArrayList<>();
        int[] last = null;
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            int x = (int) Math.floor(from[0] + dx * t), y = (int) Math.floor(from[1] + dy * t);
            int z = (int) Math.floor(from[2] + dz * t);
            if (last != null && last[0] == x && last[1] == y && last[2] == z) continue;
            last = new int[]{x, y, z};
            out.add(last);
        }
        return out;
    }

    /** Whether the way to the bed takes long enough to be worth hiding for. */
    public static boolean needed(int ticksLeft, double minSeconds) {
        return ticksLeft > 0 && ticksLeft >= minSeconds * 20;
    }

    /** Whether turning away from the block now throws away more than {@code most} ticks of mining. */
    public static boolean losesTooMuch(int blockTicks, double done, int most) {
        return blockTicks != Integer.MAX_VALUE && blockTicks * done > most;
    }
}
