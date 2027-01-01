package dev.erebus.client.module.combat.pearl;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What the blocks make of a pearl that ends at some place: where you come out, what you fall to, and whether that is
 * somewhere to be. One answer for everything that throws pearls.
 *
 * @param at    where you come out, pushed clear of the blocks around
 * @param floor the floor you then fall to
 * @param why   what is wrong with it, or null
 */
public record LandingSpot(Vec3 at, double floor, @Nullable String why) {
    /** How far below the landing the floor may be before it is a fall we refuse. */
    private static final double MAX_DROP = 6;

    /** What a pearl that ends at {@code tele} does with this player. */
    public static LandingSpot of(LocalPlayer player, Vec3 tele) {
        Level level = player.level();
        if (!level.hasChunkAt(BlockPos.containing(tele))) return new LandingSpot(tele, 0, "unloaded chunk");
        float w = player.getBbWidth() / 2, h = player.getBbHeight();
        AABB body = new AABB(tele.x - w, tele.y, tele.z - w, tele.x + w, tele.y + h, tele.z + w);
        AABB free = null;
        // the teleport puts you there anyway: the client pushes you sideways out of a wall, and a head in a ceiling
        // falls out of it; nothing lifts you, so only those shifts count
        outer:
        for (double dy : new double[]{0, -0.5, -1.0}) {
            for (double[] d : new double[][]{{0, 0}, {0.32, 0}, {-0.32, 0}, {0, 0.32}, {0, -0.32}, {0.32, 0.32},
                    {0.32, -0.32}, {-0.32, 0.32}, {-0.32, -0.32}}) {
                AABB b = body.move(d[0], dy, d[1]);
                if (level.noBlockCollision(player, b)) {
                    free = b;
                    break outer;
                }
            }
        }
        if (free == null) return new LandingSpot(tele, 0, "inside blocks");
        double drop = Shapes.collide(Direction.Axis.Y, free,
                level.getBlockCollisions(null, free.expandTowards(0, -MAX_DROP, 0)), -MAX_DROP);
        Vec3 at = new Vec3((free.minX + free.maxX) / 2, free.minY, (free.minZ + free.maxZ) / 2);
        if (drop <= -MAX_DROP + 1e-4) return new LandingSpot(at, 0, "no floor under the landing");
        double floor = free.minY + drop;
        return new LandingSpot(at, floor, hazardAt(level, new Vec3(at.x, floor, at.z), w, h));
    }

    /** The {@link #hazard} of the blocks in and under a body whose feet are here. */
    private static @Nullable String hazardAt(Level level, Vec3 feet, float w, float h) {
        AABB box = new AABB(feet.x - w, feet.y, feet.z - w, feet.x + w, feet.y + h, feet.z + w).inflate(0.05);
        List<BlockState> around = new ArrayList<>(), below = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 0.5, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            (p.getY() < feet.y - 0.01 ? below : around).add(level.getBlockState(p));
        }
        return hazard(around, below);
    }

    /**
     * Something at a landing you wouldn't want to stand in or on, or null.
     *
     * @param around the blocks at feet level and up
     * @param below  the blocks under the feet
     */
    public static @Nullable String hazard(Iterable<BlockState> around, Iterable<BlockState> below) {
        for (BlockState s : around) {
            String why = harm(s);
            if (why != null) return why;
        }
        for (BlockState s : below) {
            String why = harm(s);
            if (why != null) return why;
            if (s.is(Blocks.MAGMA_BLOCK)) return "magma"; // it only burns what stands on it
        }
        return null;
    }

    /** What is bad about a block wherever it touches you, or null. */
    private static @Nullable String harm(BlockState s) {
        // the fluid, not its tag: tags aren't bound without a world, as in unit tests; flowing lava is this fluid too
        if (s.getFluidState().getType() == Fluids.LAVA) return "lava";
        if (s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE)
                || (s.getBlock() instanceof CampfireBlock && CampfireBlock.isLitCampfire(s))) return "fire";
        if (s.is(Blocks.COBWEB)) return "a cobweb";
        if (s.is(Blocks.POWDER_SNOW)) return "powder snow";
        if (s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE)) {
            return "a block that hurts";
        }
        return null;
    }
}
