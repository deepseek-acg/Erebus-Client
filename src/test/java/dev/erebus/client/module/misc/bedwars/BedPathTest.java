package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class BedPathTest {
    private static final BlockPos FOOT = new BlockPos(0, 64, 0), HEAD = new BlockPos(1, 64, 0);

    /** Ticks for a block at this distance from the bed, on ground that takes 100 a block. */
    private static BedPath.Cost cover(int... layers) {
        return (x, y, z) -> {
            if (y < 64) return 100;
            int d = Math.min(Math.abs(x), Math.abs(x - 1)) + (y - 64) + Math.abs(z);
            return d == 0 || d > layers.length ? 0 : layers[d - 1];
        };
    }

    @Test
    void anOpenBedTakesNothing() {
        assertEquals(0, BedPath.ticks(FOOT, HEAD, cover(), 5));
    }

    @Test
    void everyLayerCounts() {
        assertEquals(188 + 10, BedPath.ticks(FOOT, HEAD, cover(188, 10), 5));
    }

    @Test
    void theWeakSpotIsTheWayIn() {
        BedPath.Cost solid = cover(188, 10);
        assertEquals(10, BedPath.ticks(FOOT, HEAD, (x, y, z) -> x == 0 && y == 65 && z == 0 ? 0
                : solid.ticks(x, y, z), 5));
    }

    @Test
    void diggingUnderCountsToo() {
        // the ground at 10 a block: down beside the cover, two across and up beats 188 of obsidian
        BedPath.Cost soft = (x, y, z) -> y < 64 ? 10 : cover(188).ticks(x, y, z);
        assertEquals(30, BedPath.ticks(FOOT, HEAD, soft, 5));
    }

    @Test
    void whatNeverBreaksIsGoneRound() {
        BedPath.Cost one = (x, y, z) -> z == 0 && y == 65 ? BedPath.NEVER : cover(30).ticks(x, y, z);
        assertEquals(30, BedPath.ticks(FOOT, HEAD, one, 5));
        assertEquals(-1, BedPath.ticks(FOOT, HEAD, (x, y, z) -> BedPath.NEVER, 5));
    }
}
