package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class BedCoverTest {
    private static final BlockPos FOOT = new BlockPos(0, 0, 0), HEAD = new BlockPos(0, 0, 1);

    private static boolean bed(int x, int y, int z) {
        return x == 0 && y == 0 && (z == 0 || z == 1);
    }

    private static BedCover.Solid box(int k) {
        return (x, y, z) -> !bed(x, y, z) && Math.abs(x) <= k && y >= 0 && y <= k && z >= -k && z <= 1 + k;
    }

    private static BedCover.Solid pyramid(int k) {
        return (x, y, z) -> !bed(x, y, z) && y >= 0
                && Math.abs(x) + y + Math.min(Math.abs(z), Math.abs(z - 1)) <= k;
    }

    private static int layers(BedCover.Solid s) {
        return BedCover.layers(FOOT, HEAD, s);
    }

    @Test
    void boxesAndPyramidsCountTheSame() {
        for (int k = 0; k <= 5; k++) {
            assertEquals(k, layers(box(k)));
            assertEquals(k, layers(pyramid(k)));
        }
    }

    @Test
    void theTunnelYouDigTakesNoLayersAway() {
        BedCover.Solid whole = box(3);
        // two high and all the way in to one side of the bed
        assertEquals(3, layers((x, y, z) -> whole.at(x, y, z) && !(z == 0 && x < 0 && y <= 1)));
        // straight down onto it
        assertEquals(3, layers((x, y, z) -> whole.at(x, y, z) && !(x == 0 && z == 0 && y > 0)));
    }

    @Test
    void aWallBesideTheBedIsNotACover() {
        assertEquals(0, layers((x, y, z) -> x >= 1 && x <= 4));
        assertEquals(1, layers((x, y, z) -> x >= 1 && x <= 4 || box(1).at(x, y, z)));
    }

    @Test
    void aHoleInsideCountsAsNoLayerButDoesNotEndTheCover() {
        BedCover.Solid whole = box(3);
        assertEquals(2, layers((x, y, z) -> whole.at(x, y, z) && !box(1).at(x, y, z)));
        assertEquals(0, layers((x, y, z) -> box(4).at(x, y, z) && !box(2).at(x, y, z))); // a room around it
    }

    @Test
    void theCoverReachesAsFarAsItsLayers() {
        assertTrue(BedCover.covers(new BlockPos(2, 0, 0), FOOT, HEAD, 2, false));
        assertTrue(BedCover.covers(new BlockPos(-2, 2, 3), FOOT, HEAD, 2, false)); // a corner of the box
        assertFalse(BedCover.covers(new BlockPos(3, 0, 0), FOOT, HEAD, 2, false));
        assertTrue(BedCover.covers(new BlockPos(1, 0, 0), FOOT, HEAD, 0, false)); // the last block beside it
    }

    @Test
    void theFloorOnlyCountsWhileYouMineIt() {
        assertFalse(BedCover.covers(new BlockPos(1, -1, 0), FOOT, HEAD, 2, false));
        assertTrue(BedCover.covers(new BlockPos(1, -1, 0), FOOT, HEAD, 2, true));
    }
}
