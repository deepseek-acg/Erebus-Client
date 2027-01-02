package dev.erebus.client.bot;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: places no step should lead through. The floor fills the cells at y 63, so a body stands at y 64. */
class BadPlaceTest {
    private final Set<BlockPos> harm = new HashSet<>(), holes = new HashSet<>();
    private int floor = 63;

    private final BadPlace.Blocks blocks = new BadPlace.Blocks() {
        @Override
        public boolean harms(int x, int y, int z) {
            return harm.contains(new BlockPos(x, y, z));
        }

        @Override
        public boolean holds(int x, int y, int z) {
            return y <= floor && !holes.contains(new BlockPos(x, 0, z));
        }
    };

    private boolean bad(double x, double y, double z) {
        return BadPlace.at(new AABB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3), blocks);
    }

    @Test
    void flatGroundIsFine() {
        assertFalse(bad(0.5, 64, 0.5));
        assertFalse(bad(0.5, 65.25, 0.5)); // at the top of a jump
    }

    @Test
    void lavaOrFireAtTheFeetIsBad() {
        harm.add(new BlockPos(0, 64, 0));
        assertTrue(bad(0.5, 64, 0.5));
        assertFalse(bad(0.5, 65, 0.5)); // jumped over it
    }

    @Test
    void aCobwebAtTheHeadIsBad() {
        harm.add(new BlockPos(0, 65, 0));
        assertTrue(bad(0.5, 64, 0.5));
    }

    @Test
    void touchingItWithTheSideIsEnough() {
        harm.add(new BlockPos(1, 64, 0));
        assertTrue(bad(0.8, 64, 0.5));
        assertFalse(bad(0.7, 64, 0.5)); // right beside it
    }

    @Test
    void threeBlocksDownIsFineFourIsNot() {
        floor = 60;
        assertFalse(bad(0.5, 64, 0.5));
        floor = 59;
        assertTrue(bad(0.5, 64, 0.5));
    }

    @Test
    void anEdgeStillCarriesUs() {
        holes.add(new BlockPos(1, 0, 0));
        assertFalse(bad(1.2, 64, 0.5)); // the middle is over the hole already
        assertTrue(bad(1.3, 64, 0.5));
    }
}
