package dev.erebus.client.module.movement;

import dev.erebus.client.module.movement.antivoid.Footing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The level's blocks as {@link Footing}: what the falls Anti Void and Block Clutch forecast land on and run into. */
final class LevelFooting {
    private static final Minecraft mc = Minecraft.getInstance();

    private LevelFooting() {
    }

    /** Everything a fall comes down on, slabs, stairs, carpet and water too, and the sides it is stopped by. */
    static Footing of(LocalPlayer p) {
        ClutchMath.Tops tops = AutoClutch.tops(p);
        CollisionContext ctx = CollisionContext.of(p);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Open open = new Open(p.blockPosition(), ctx);
        return new Footing(new Footing.Blocks() {
            private VoxelShape shape(int x, int y, int z) {
                return mc.level.getBlockState(pos.set(x, y, z)).getCollisionShape(mc.level, pos, ctx);
            }

            @Override
            public double topAt(int x, int y, int z, double minX, double minZ, double maxX, double maxZ,
                                double fromY) {
                return tops.topAt(x, y, z, minX, minZ, maxX, maxZ, fromY);
            }

            @Override
            public boolean covers(int x, int y, int z, double minX, double minZ, double maxX, double maxZ,
                                  double from, double to) {
                VoxelShape shape = shape(x, y, z);
                if (shape.isEmpty()) return false;
                AABB part = new AABB(minX - x, from - y, minZ - z, maxX - x, to - y, maxZ - z);
                for (AABB box : shape.toAabbs()) {
                    if (box.minY < part.maxY && box.maxY > part.minY && box.minX <= part.minX && box.maxX >= part.maxX
                            && box.minZ <= part.minZ && box.maxZ >= part.maxZ) return true;
                }
                return false;
            }

            @Override
            public double slide(int x, int y, int z, int axis, double[] box, double by) {
                VoxelShape shape = shape(x, y, z);
                if (shape.isEmpty()) return by;
                return shape.collide(Direction.Axis.VALUES[axis], new AABB(box[0] - x, box[1] - y, box[2] - z,
                        box[3] - x, box[4] - y, box[5] - z), by);
            }

            @Override
            public boolean nothing(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
                return open.all(minX, minZ, maxX, maxZ, fromY, toY) || onlyAir(minX, minZ, maxX, maxZ, fromY, toY);
            }
        });
    }

    /**
     * Whether the chunk sections here, and a block below, hold nothing at all: true for nearly all of a fall over the
     * void, and far cheaper to ask than every block in reach.
     */
    private static boolean onlyAir(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
        int low = Math.max(Mth.floor(toY) - 1, mc.level.getMinY()) >> 4;
        int high = Math.min(Mth.floor(fromY), mc.level.getMaxY()) >> 4;
        for (int x = Mth.floor(minX) >> 4; x <= Mth.floor(maxX) >> 4; x++) {
            for (int z = Mth.floor(minZ) >> 4; z <= Mth.floor(maxZ) >> 4; z++) {
                LevelChunk chunk = mc.level.getChunkSource().getChunk(x, z, false);
                if (chunk == null) continue;
                for (int y = low; y <= high; y++) {
                    if (!chunk.getSection(chunk.getSectionIndexFromSectionY(y)).hasOnlyAir()) return false;
                }
            }
        }
        return true;
    }

    /**
     * Which blocks near the player stop nothing: asked of the level once, then remembered for as long as this footing
     * is used (a tick). One plan follows hundreds of flights through the same few blocks.
     */
    private static final class Open {
        private static final int WIDE = 12, UP = 4, HEIGHT = 32;
        private final int x0, y0, z0;
        /** 0: not asked yet, 1: nothing to land on or run into, 2: something. */
        private byte[] seen;
        private final CollisionContext ctx;
        private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

        Open(BlockPos middle, CollisionContext ctx) {
            this.ctx = ctx;
            x0 = middle.getX() - WIDE;
            y0 = middle.getY() + UP - HEIGHT;
            z0 = middle.getZ() - WIDE;
        }

        /** Whether every block these bounds touch, and the ones a block below, is open; false for any out of range. */
        boolean all(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
            for (int y = Mth.floor(toY) - 1; y <= Mth.floor(fromY); y++) {
                for (int x = Mth.floor(minX); x <= Mth.floor(maxX); x++) {
                    for (int z = Mth.floor(minZ); z <= Mth.floor(maxZ); z++) {
                        if (!open(x, y, z)) return false;
                    }
                }
            }
            return true;
        }

        private boolean open(int x, int y, int z) {
            int dx = x - x0, dy = y - y0, dz = z - z0;
            if (dx < 0 || dz < 0 || dy < 0 || dx > 2 * WIDE || dz > 2 * WIDE || dy >= HEIGHT) return false;
            if (seen == null) seen = new byte[(2 * WIDE + 1) * (2 * WIDE + 1) * HEIGHT];
            int i = (dy * (2 * WIDE + 1) + dz) * (2 * WIDE + 1) + dx;
            if (seen[i] == 0) {
                BlockState state = mc.level.getBlockState(at.set(x, y, z));
                seen[i] = (byte) (state.isAir() || state.getFluidState().isEmpty()
                        && state.getCollisionShape(mc.level, at, ctx).isEmpty() ? 1 : 2);
            }
            return seen[i] == 1;
        }
    }
}
