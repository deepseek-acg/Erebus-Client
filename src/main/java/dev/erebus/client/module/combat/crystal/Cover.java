package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Which lines a blast opens for the next one. A block between a crystal and the opponent shields them from that
 * crystal, but a blast breaks what it reaches (MC ServerExplosion.calculateExplodedPositions), and the next crystal on
 * the same base then hits them in full. Dirt, stone or planks go in one; obsidian never does.
 */
public final class Cover {
    /**
     * Share of the blast's power counted on. The game rolls 0.7 to 1.3 for every ray, and a block near the crystal is
     * met by several, so this is about the least that usually gets through.
     */
    static final float POWER_SHARE = 0.85f;
    /** The game's own step along a blast ray, and what a step costs it in the air. */
    private static final double STEP = 0.3;
    private static final float STEP_COST = 0.22500001f;

    private Cover() {
    }

    /** The blocks around a blast, as {@link #opens} asks for them. */
    public interface Blocks {
        /** Blast resistance of what is at {@code pos}, or a negative number where there is nothing to break. */
        float resistance(BlockPos pos);

        /** Whether the block at {@code pos} stops the line from {@code a} to {@code b}. */
        boolean stops(BlockPos pos, Vec3 a, Vec3 b);
    }

    /** Whether the line from {@code center} to {@code point} is clear after a blast of {@code power} there. */
    public static boolean opens(Vec3 center, Vec3 point, float power, Blocks blocks) {
        Vec3 line = point.subtract(center);
        double length = line.length();
        if (length < 1e-6) return true;
        Vec3 dir = line.scale(1 / length);
        Set<BlockPos> broken = new HashSet<>();
        float left = power * POWER_SHARE;
        for (double d = 0; d <= length && left > 0; d += STEP) {
            BlockPos pos = BlockPos.containing(center.add(dir.scale(d)));
            float resistance = blocks.resistance(pos);
            if (resistance >= 0) {
                left -= (resistance + 0.3f) * 0.3f;
                if (left > 0) broken.add(pos);
            }
            left -= STEP_COST;
        }
        return clear(center, point, dir, broken, blocks);
    }

    /** Whether every block the line really passes through is broken (the steps above can skip a corner). */
    private static boolean clear(Vec3 from, Vec3 to, Vec3 dir, Set<BlockPos> broken, Blocks blocks) {
        BlockPos pos = BlockPos.containing(from), end = BlockPos.containing(to);
        int sx = dir.x > 0 ? 1 : -1, sy = dir.y > 0 ? 1 : -1, sz = dir.z > 0 ? 1 : -1;
        double tx = next(from.x, pos.getX(), dir.x);
        double ty = next(from.y, pos.getY(), dir.y);
        double tz = next(from.z, pos.getZ(), dir.z);
        double dx = cellLength(dir.x), dy = cellLength(dir.y), dz = cellLength(dir.z);
        double length = to.distanceTo(from);
        for (int guard = 0; guard < 64; guard++) {
            if (!broken.contains(pos) && blocks.stops(pos, from, to)) return false;
            if (pos.equals(end) || Math.min(tx, Math.min(ty, tz)) > length) return true;
            if (tx <= ty && tx <= tz) {
                pos = pos.relative(Direction.Axis.X, sx);
                tx += dx;
            } else if (ty <= tz) {
                pos = pos.relative(Direction.Axis.Y, sy);
                ty += dy;
            } else {
                pos = pos.relative(Direction.Axis.Z, sz);
                tz += dz;
            }
        }
        return true;
    }

    /** How much of the line one cell takes on one axis. */
    private static double cellLength(double dir) {
        return dir == 0 ? Double.MAX_VALUE : 1 / Math.abs(dir);
    }

    /** How far along the line the next cell border on one axis is. */
    private static double next(double at, int cell, double dir) {
        if (dir == 0) return Double.MAX_VALUE;
        return dir > 0 ? (cell + 1 - at) / dir : (at - cell) / -dir;
    }
}
