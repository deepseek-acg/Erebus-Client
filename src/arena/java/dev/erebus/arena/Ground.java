package dev.erebus.arena;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * The ground a match starts on: flat, the same every time, and made of what crystals can blow up, down to bedrock. A
 * barrier wall keeps the fight on it; no crystal can stand on a barrier.
 */
final class Ground {
    /** Where feet are at the start. */
    static final int FLOOR = 76;
    private static final int BOTTOM = 63, TOP = 99;
    /** From the middle to the last block of ground; the wall is one further out. */
    private static final int HALF = 24;
    /** Tell the clients, but don't let neighbours react: grass would drop off half-built ground. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private Ground() {
    }

    /** Puts every block back and removes everything that isn't a player: crystals, items, pearls. */
    static void reset(ServerLevel level) {
        List<Entity> gone = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (!(e instanceof Player)) gone.add(e);
        gone.forEach(Entity::discard);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = -HALF - 1; x <= HALF + 1; x++) {
            for (int z = -HALF - 1; z <= HALF + 1; z++) {
                boolean wall = Math.abs(x) > HALF || Math.abs(z) > HALF;
                for (int y = BOTTOM; y <= TOP; y++) {
                    BlockState want = wall ? Blocks.BARRIER.defaultBlockState() : at(y);
                    if (level.getBlockState(at.set(x, y, z)) != want) level.setBlock(at, want, FLAGS);
                }
            }
        }
    }

    private static BlockState at(int y) {
        if (y == BOTTOM) return Blocks.BEDROCK.defaultBlockState();
        if (y < FLOOR - 4) return Blocks.STONE.defaultBlockState();
        if (y < FLOOR - 1) return Blocks.DIRT.defaultBlockState();
        if (y == FLOOR - 1) return Blocks.GRASS_BLOCK.defaultBlockState();
        return Blocks.AIR.defaultBlockState();
    }
}
