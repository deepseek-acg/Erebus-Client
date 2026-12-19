package dev.erebus.client.module.movement.antivoid;

import java.util.Arrays;

/**
 * Forecasts your own fall: where the feet go tick by tick with air physics and no keys held, and how many ticks are
 * left before the feet pass the void kill height. A fall that lands first is no void fall: a standable block under any
 * corner of the player's 0.6-wide box at any point of the path, with its top between the feet and the kill height,
 * returns no forecast.
 */
public final class VoidFall {
    /** Half the player's width: the box's corner columns. */
    private static final double HALF_WIDTH = 0.3;
    private static final double GRAVITY = 0.08;
    private static final double AIR_DRAG = 0.91;
    private static final double VERTICAL_DRAG = 0.98;

    private VoidFall() {
    }

    /** Safe ground: a solid top at block (x, y, z) with two free blocks above it. */
    public interface Ground {
        boolean standable(int x, int y, int z);
    }

    /**
     * A void fall: {@code ticksToVoid} is the first tick the feet are below the kill height; {@code path} holds the
     * feet position per tick, x y z interleaved, the start first ({@code path[3t..3t+2]} is after tick t).
     */
    public record Result(int ticksToVoid, double[] path) {
    }

    /**
     * Steps the fall from the feet position {@code (x, y, z)} and motion {@code (vx, vy, vz)} with air physics and no
     * keys held until the feet pass {@code killY} or {@code maxTicks} pass. Null when the fall lands first (ground
     * under a corner column) or is still falling at {@code maxTicks}.
     */
    public static Result forecast(double x, double y, double z, double vx, double vy, double vz, double killY, Ground ground,
                                  int maxTicks) {
        double[] path = new double[(maxTicks + 1) * 3];
        path[0] = x;
        path[1] = y;
        path[2] = z;
        if (hasGround(x, y, z, killY, ground)) return null;
        for (int tick = 1; tick <= maxTicks; tick++) {
            vy = (vy - GRAVITY) * VERTICAL_DRAG;
            vx *= AIR_DRAG;
            vz *= AIR_DRAG;
            x += vx;
            y += vy;
            z += vz;
            path[tick * 3] = x;
            path[tick * 3 + 1] = y;
            path[tick * 3 + 2] = z;
            if (y < killY) return new Result(tick, Arrays.copyOf(path, (tick + 1) * 3));
            if (hasGround(x, y, z, killY, ground)) return null;
        }
        return null;
    }

    /** Whether any corner column of the box has a standable top between the feet and the kill height. */
    private static boolean hasGround(double x, double y, double z, double killY, Ground ground) {
        int from = (int) Math.ceil(killY);
        int to = (int) Math.floor(y);
        if (from > to) return false;
        int x0 = (int) Math.floor(x - HALF_WIDTH), x1 = (int) Math.floor(x + HALF_WIDTH);
        int z0 = (int) Math.floor(z - HALF_WIDTH), z1 = (int) Math.floor(z + HALF_WIDTH);
        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                for (int top = from; top <= to; top++) {
                    if (ground.standable(bx, top - 1, bz)) return true;
                }
            }
        }
        return false;
    }
}
