package dev.erebus.client.bot;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * Places no step should lead through: the body would touch something that hurts or holds it, or has no ground close
 * below.
 *
 * <p>Pure: it asks for the blocks through {@link Blocks}. It is asked for every tick of every step, so it looks at as
 * few of them as it can.
 */
final class BadPlace {
    /** A fall of more blocks than this hurts. */
    private static final double FALL = 3;
    /** A body flush with a block doesn't touch it. */
    private static final double TOUCH = 1e-6;

    private BadPlace() {
    }

    /** The blocks around. */
    interface Blocks {
        /** Lava, fire or cobweb. */
        boolean harms(int x, int y, int z);

        /** Something to stand on. */
        boolean holds(int x, int y, int z);
    }

    static boolean at(AABB body, Blocks blocks) {
        int feet = Mth.floor(body.minY + TOUCH), head = Mth.floor(body.maxY - TOUCH);
        // the lowest block whose top is still close enough
        int lowest = Mth.ceil(body.minY - FALL - 1 - TOUCH);
        int lastX = Mth.floor(body.maxX - TOUCH), lastZ = Mth.floor(body.maxZ - TOUCH);
        boolean ground = false;
        for (int x = Mth.floor(body.minX + TOUCH); x <= lastX; x++) {
            for (int z = Mth.floor(body.minZ + TOUCH); z <= lastZ; z++) {
                for (int y = feet; y <= head; y++) if (blocks.harms(x, y, z)) return true;
                // one column is enough: on an edge the middle of the body may be over the drop already
                for (int y = feet; !ground && y >= lowest; y--) ground = blocks.holds(x, y, z);
            }
        }
        return !ground;
    }
}
