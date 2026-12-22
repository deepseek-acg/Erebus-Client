package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.movement.BridgeMath;
import dev.erebus.client.module.movement.ClutchMath;

/**
 * The blocks as a falling body meets them: the tops it can come down on, and the sides that stop it. Every forecast of
 * Anti Void goes by this one class, in the game and in the tests.
 *
 * <p>The side of a thick island is a stack of blocks, and each of them has a top. None of those is a landing: a top
 * counts only where there is room to stand on it.
 */
public final class Footing implements VoidFall.Terrain {
    /** What one block is made of, asked of the game's level or of a test world. */
    public interface Blocks extends ClutchMath.Tops {
        /**
         * Whether the block at (x, y, z) leaves nothing free of this part of its column between the heights
         * {@code from} and {@code to}. A ladder or a fence post does: you can stand beside it.
         */
        boolean covers(int x, int y, int z, double minX, double minZ, double maxX, double maxZ, double from,
                       double to);

        /** How far of {@code by} this box gets along the axis (0 x, 1 y, 2 z) before this block stops it. */
        double slide(int x, int y, int z, int axis, double[] box, double by);

        /** Whether there is surely no block between these heights here, for a quick answer; false if in doubt. */
        default boolean nothing(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
            return false;
        }
    }

    /** Boxes that only touch do not overlap; the game leaves the same room (Shapes.collide). */
    private static final double TOUCH = 1.0E-7;

    private final Blocks blocks;

    public Footing(Blocks blocks) {
        this.blocks = blocks;
    }

    @Override
    public double below(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
        if (blocks.nothing(minX, minZ, maxX, maxZ, fromY, toY)) return Double.NEGATIVE_INFINITY;
        if (maxX - minX > 2 * TOUCH && maxZ - minZ > 2 * TOUCH) { // pressed against a side is not on its top
            minX += TOUCH;
            minZ += TOUCH;
            maxX -= TOUCH;
            maxZ -= TOUCH;
        }
        return ClutchMath.shapeFloor((x, y, z, x0, z0, x1, z1, feet) -> {
            double top = blocks.topAt(x, y, z, x0, z0, x1, z1, feet);
            return top == Double.NEGATIVE_INFINITY || buried(x, y, z, x0, z0, x1, z1, top)
                    ? Double.NEGATIVE_INFINITY : top;
        }, minX, minZ, maxX, maxZ, fromY, toY);
    }

    /** Whether the blocks above leave no room to stand on this top of the block at (x, y, z). */
    private boolean buried(int x, int y, int z, double minX, double minZ, double maxX, double maxZ, double top) {
        double x0 = Math.max(minX, x), z0 = Math.max(minZ, z), x1 = Math.min(maxX, x + 1), z1 = Math.min(maxZ, z + 1);
        double head = top + BridgeMath.HEIGHT;
        for (int above = y + 1; above < head; above++) {
            if (blocks.covers(x, above, z, x0, z0, x1, z1, top, head)) return true;
        }
        return false;
    }

    @Override
    public double slide(int axis, double[] box, double by) {
        double minX = box[0], minY = box[1], minZ = box[2], maxX = box[3], maxY = box[4], maxZ = box[5];
        switch (axis) {
            case 0 -> {
                minX += Math.min(by, 0);
                maxX += Math.max(by, 0);
            }
            case 1 -> {
                minY += Math.min(by, 0);
                maxY += Math.max(by, 0);
            }
            default -> {
                minZ += Math.min(by, 0);
                maxZ += Math.max(by, 0);
            }
        }
        if (blocks.nothing(minX, minZ, maxX, maxZ, maxY, minY)) return by;
        double left = by;
        // one block further down as well: a fence or a wall reaches half into the block above it
        for (int y = floor(minY + TOUCH) - 1; y <= floor(maxY - TOUCH); y++) {
            for (int x = floor(minX + TOUCH); x <= floor(maxX - TOUCH); x++) {
                for (int z = floor(minZ + TOUCH); z <= floor(maxZ - TOUCH); z++) {
                    left = blocks.slide(x, y, z, axis, box, left);
                    if (Math.abs(left) < TOUCH) return 0;
                }
            }
        }
        return left;
    }

    private static int floor(double d) {
        return (int) Math.floor(d);
    }
}
