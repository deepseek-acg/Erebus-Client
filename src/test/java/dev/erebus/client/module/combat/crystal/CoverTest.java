package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: which lines a crystal's blast opens for the next one. */
class CoverTest {
    private static final float DIRT = 0.5f, STONE = 6, OBSIDIAN = 1200;
    private static final Vec3 CRYSTAL = new Vec3(0.5, 1, 0.5);

    private final Map<BlockPos, Float> blocks = new HashMap<>();

    private boolean opens(Vec3 point) {
        return Cover.opens(CRYSTAL, point, 6, new Cover.Blocks() {
            @Override
            public float resistance(BlockPos pos) {
                return blocks.getOrDefault(pos, -1f);
            }

            @Override
            public boolean stops(BlockPos pos, Vec3 a, Vec3 b) {
                return blocks.containsKey(pos);
            }
        });
    }

    @Test
    void anOpenLineStaysOpen() {
        assertTrue(opens(new Vec3(0.5, 1.5, 3.5)));
        assertTrue(opens(CRYSTAL));
    }

    @Test
    void dirtAndStoneComeDown() {
        blocks.put(new BlockPos(0, 1, 2), DIRT);
        assertTrue(opens(new Vec3(0.5, 1.5, 3.5)));
        blocks.put(new BlockPos(0, 1, 2), STONE);
        assertTrue(opens(new Vec3(0.5, 1.5, 3.5)));
    }

    @Test
    void obsidianDoesNot() {
        blocks.put(new BlockPos(0, 1, 2), OBSIDIAN);
        assertFalse(opens(new Vec3(0.5, 1.5, 3.5)));
    }

    @Test
    void dirtInFrontOfObsidianIsNoOpening() {
        blocks.put(new BlockPos(0, 1, 1), DIRT);
        blocks.put(new BlockPos(0, 1, 2), OBSIDIAN);
        assertFalse(opens(new Vec3(0.5, 1.5, 3.5)));
    }

    @Test
    void aThickWallIsTooMuch() {
        for (int z = 1; z <= 4; z++) blocks.put(new BlockPos(0, 1, z), STONE);
        assertFalse(opens(new Vec3(0.5, 1.5, 5.5)));
    }

    @Test
    void worksInEveryDirection() {
        blocks.put(new BlockPos(-2, 1, 0), DIRT);
        assertTrue(opens(new Vec3(-2.5, 1.5, 0.5)));
        blocks.put(new BlockPos(-2, 1, 0), OBSIDIAN);
        assertFalse(opens(new Vec3(-2.5, 1.5, 0.5)));
        blocks.put(new BlockPos(0, 3, 0), OBSIDIAN);
        assertFalse(opens(new Vec3(0.5, 4.5, 0.5)));
        blocks.put(new BlockPos(0, 0, -1), OBSIDIAN);
        assertFalse(opens(new Vec3(0.5, 0, -1.5)));
    }
}
