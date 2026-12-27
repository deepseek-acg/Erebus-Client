package dev.erebus.client.module.combat.crystal;

import dev.erebus.client.module.combat.AnchorSequence;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The vanilla placement rules of design §3.2, exactly: what the server's {@code EndCrystalItem.useOn} and
 * {@code BlockItem.canPlace} would accept, checked against the client's copy of the world.
 */
public final class PlaceRules {
    /** Half the width of a player, for the footprint {@link #floor} stands on. */
    private static final double FOOT = 0.3;
    /** How far down {@link #floor} looks. */
    private static final int FLOOR_DEPTH = 6;
    /** A standing player's height, for {@link #floor}'s walls. */
    private static final double BODY_HEIGHT = 1.8;

    private PlaceRules() {
    }

    /** How an obsidian block would go into a cell. */
    public enum BlockPlan {
        /** Not possible. */
        NONE,
        /** The cell is air: click the UP face of the solid block under it. */
        ON_SUPPORT,
        /** The cell holds something replaceable (short grass, one snow layer): click the cell itself, any face. */
        REPLACE
    }

    /** OBSIDIAN or BEDROCK, the only blocks a crystal goes on (MC EndCrystalItem.java:25-28). */
    public static boolean isBase(BlockState s) {
        return s.is(Blocks.OBSIDIAN) || s.is(Blocks.BEDROCK);
    }

    /** The box the server checks for entities: {@code (x, y+1, z) .. (x+1, y+3, z+1)} (MC EndCrystalItem.java:34-39). */
    public static AABB crystalColumn(BlockPos base) {
        return new AABB(base.getX(), base.getY() + 1, base.getZ(), base.getX() + 1, base.getY() + 3, base.getZ() + 1);
    }

    /** A crystal's 2×2×2 bounding box on this base: {@code (x−.5, y+1, z−.5) .. (x+1.5, y+3, z+1.5)} (MC EntityType.java:418-426). */
    public static AABB crystalBox(BlockPos base) {
        return new AABB(base.getX() - 0.5, base.getY() + 1, base.getZ() - 0.5, base.getX() + 1.5, base.getY() + 3, base.getZ() + 1.5);
    }

    /**
     * Whether the crystal's own 2×2×2 box is free of {@code bodies}: the space a crystal placed here will hold, which
     * reaches half a block past every side of the base (wider than the block column above it).
     */
    public static boolean crystalBoxClear(BlockPos base, List<AABB> bodies) {
        return crystalSpaceClear(base, bodies, MAX_BODY_MARGIN);
    }

    /**
     * Whether {@code bodies} stay out of the block column above the base (the space the server checks, MC
     * EndCrystalItem.java:34-39) widened by {@code margin} blocks on every side. {@link #MAX_BODY_MARGIN} is the crystal's
     * whole 2×2×2 box; 0 is the server's rule exactly.
     */
    public static boolean crystalSpaceClear(BlockPos base, List<AABB> bodies, double margin) {
        AABB space = crystalColumn(base).inflate(margin, 0, margin);
        for (AABB b : bodies) if (b.intersects(space)) return false;
        return true;
    }

    /** The widest margin: half a block past the column on every side, the crystal's own box. */
    public static final double MAX_BODY_MARGIN = 0.5;
    /** Ticks of the opponent's own movement the margin covers: a walk (0.22 blocks a tick) or faster gets the whole box. */
    static final double MARGIN_TICKS = 2.5;

    /**
     * How far past the server's column the opponent's predicted body has to stay, from how fast they move across the
     * ground (blocks a tick). The server only checks the column, so for someone standing still the column is the rule:
     * the block beside their feet, the strongest base there is, takes a crystal (0.9.12 placed it there; the whole box
     * kept it out from 0.9.13 on, and every blast came from a block further away, about 30% weaker). A moving body is
     * where the prediction can be off, and there the first click on the base beside their feet was refused in 3 of 12
     * fights against a strafer at 120 ms with the column alone and in none with the whole box; walking speed and up
     * keeps the whole box.
     */
    public static double bodyMargin(double groundSpeed) {
        if (!(groundSpeed > 0)) return 0;
        return Math.min(MAX_BODY_MARGIN, groundSpeed * MARGIN_TICKS);
    }

    /**
     * {@code EndCrystalItem.useOn}: the base is OBSIDIAN or BEDROCK, the block above is exactly air
     * ({@code isEmptyBlock}, MC LevelReader.java:90-92: fire, snow, grass and water all fail), and the column meets no
     * non-spectator, non-removed entity of {@code entities} except {@code ignore} (items, XP orbs, arrows, crystals and
     * players all count, MC EntityGetter.java:29-31), nor any extra box. Intersection is strict, like the server's
     * entity lookup. The target's own body is checked against its full {@link #crystalBox box} instead, by the caller.
     */
    public static boolean crystalFits(Level level, BlockPos base, List<Entity> entities, @Nullable Entity ignore, List<AABB> extraBoxes) {
        return crystalFits(level, base, entities, ignore, extraBoxes, false);
    }

    /** {@link #crystalFits(Level, BlockPos, List, Entity, List)}, with the base allowed to be an obsidian block not placed yet. */
    static boolean crystalFits(Level level, BlockPos base, List<Entity> entities, @Nullable Entity ignore, List<AABB> extraBoxes,
                               boolean plannedBase) {
        return crystalFits(level, base, entities, ignore, null, extraBoxes, plannedBase);
    }

    /** With two entities left out: a standing crystal being rated as already broken, and a target replaced by its prediction. */
    static boolean crystalFits(Level level, BlockPos base, List<Entity> entities, @Nullable Entity ignore, @Nullable Entity ignore2,
                               List<AABB> extraBoxes, boolean plannedBase) {
        if (!plannedBase && !isBase(level.getBlockState(base))) return false;
        if (!level.getBlockState(base.above()).isAir()) return false;
        return columnClear(base, entities, ignore, ignore2, extraBoxes);
    }

    /** Rule 3 alone: the column meets no counted entity and no extra box. */
    static boolean columnClear(BlockPos base, List<Entity> entities, @Nullable Entity ignore, @Nullable Entity ignore2,
                               List<AABB> extraBoxes) {
        AABB column = crystalColumn(base);
        for (AABB b : extraBoxes) if (b.intersects(column)) return false;
        for (Entity e : entities) {
            if (e == ignore || e == ignore2 || e.isSpectator() || e.isRemoved()) continue;
            if (e.getBoundingBox().intersects(column)) return false;
        }
        return true;
    }

    /**
     * How obsidian could go into {@code cell}, following {@code BlockPlaceContext} (MC BlockPlaceContext.java:27-28,
     * 50-54): an air cell over a clickable solid block is placed by clicking that block's top; a replaceable cell is
     * replaced by clicking it. A fluid cell is refused, although vanilla would replace water like any replaceable block:
     * a conservative choice (design §7 keeps fluid cells out of the candidates), not a vanilla rule.
     */
    public static BlockPlan obsidianPlan(Level level, BlockPos cell) {
        BlockState s = level.getBlockState(cell);
        if (s.isAir()) return clickableSolid(level.getBlockState(cell.below())) ? BlockPlan.ON_SUPPORT : BlockPlan.NONE;
        if (!s.canBeReplaced() || !s.getFluidState().isEmpty()) return BlockPlan.NONE;
        // a snow layer is "replaceable" in general but only replaced by a block while it is a single layer
        // (SnowLayerBlock.canBeReplaced(state, context), MC SnowLayerBlock.java:114)
        if (s.getBlock() instanceof SnowLayerBlock && s.getValue(SnowLayerBlock.LAYERS) != 1) return BlockPlan.NONE;
        // it must be clickable at all: the crosshair has to land on it
        if (s.getShape(level, cell).isEmpty()) return BlockPlan.NONE;
        return BlockPlan.REPLACE;
    }

    /**
     * {@code BlockItem.isUnobstructed} for a full cube (MC BlockItem.java:131-135, CollisionGetter.java:31-34,
     * EntityGetter.java:33-47): no non-spectator, non-removed {@code blocksBuilding} entity (living entities, crystals,
     * boats, minecarts, TNT, falling blocks; the local player included; items not) nor extra box intersects it.
     * {@code margin} inflates every box (0.25 for a "confident" early crystal click).
     */
    public static boolean obsidianUnobstructed(BlockPos cell, List<Entity> entities, List<AABB> extraBoxes, double margin) {
        return obsidianUnobstructed(cell, entities, null, extraBoxes, margin);
    }

    /** {@link #obsidianUnobstructed(BlockPos, List, List, double)} with {@code ignore} left out (a target replaced by its prediction). */
    public static boolean obsidianUnobstructed(BlockPos cell, List<Entity> entities, @Nullable Entity ignore, List<AABB> extraBoxes,
                                        double margin) {
        AABB box = new AABB(cell);
        for (AABB b : extraBoxes) if (b.inflate(margin).intersects(box)) return false;
        for (Entity e : entities) {
            if (e == ignore || e.isSpectator() || e.isRemoved() || !e.blocksBuilding) continue;
            if (e.getBoundingBox().inflate(margin).intersects(box)) return false;
        }
        return true;
    }

    /**
     * A block an obsidian click can be placed against: not air, not replaceable (it would be replaced instead), no fluid,
     * and not a block whose right-click does something else ({@link AnchorSequence#isClickable}). Conservative: a snow
     * layer of 2-7 is "replaceable" in general yet a valid support for a block (MC SnowLayerBlock.java:114-117); it is
     * refused here all the same.
     */
    public static boolean clickableSolid(BlockState s) {
        return !s.isAir() && !s.canBeReplaced() && s.getFluidState().isEmpty() && !AnchorSequence.isClickable(s);
    }

    /**
     * A {@link FlightModel.Floor} over the level's collision shapes, for a player-wide (0.6) footprint centred on (x, z):
     * a body at a block's edge still stands on it. It memoises block shapes, so build one per tick and drop it.
     */
    public static FlightModel.Floor floor(Level level) {
        Long2ObjectOpenHashMap<AABB[]> shapes = new Long2ObjectOpenHashMap<>();
        // one cursor for the floor's life: it is called per simulated tick, and only from the game thread
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        return new FlightModel.Floor() {
            private AABB[] at(int bx, int by, int bz) {
                m.set(bx, by, bz);
                long key = m.asLong();
                AABB[] boxes = shapes.get(key);
                if (boxes == null) {
                    boxes = boxesAt(level, m);
                    shapes.put(key, boxes);
                }
                return boxes;
            }

            @Override
            public double below(double x, double y, double z) {
                double top = Double.NEGATIVE_INFINITY;
                double limit = y + 1e-3;
                int x0 = (int) Math.floor(x - FOOT), x1 = (int) Math.floor(x + FOOT - 1e-9);
                int z0 = (int) Math.floor(z - FOOT), z1 = (int) Math.floor(z + FOOT - 1e-9);
                int yTop = (int) Math.floor(limit);
                for (int by = yTop; by >= yTop - FLOOR_DEPTH; by--) {
                    // fences and walls reach 0.5 into the block above, so a lower layer can't beat a top already found
                    // more than 1.5 above it
                    if (top > by + 1.5) break;
                    for (int bx = x0; bx <= x1; bx++) {
                        for (int bz = z0; bz <= z1; bz++) {
                            for (AABB b : at(bx, by, bz)) {
                                if (b.maxY > limit || b.maxY <= top) continue;
                                if (b.maxX <= x - FOOT || b.minX >= x + FOOT || b.maxZ <= z - FOOT || b.minZ >= z + FOOT) continue;
                                top = b.maxY;
                            }
                        }
                    }
                }
                return top;
            }

            @Override
            public double[] slide(double x, double y, double z, double dx, double dz) {
                if (Math.abs(dx) >= Math.abs(dz)) {
                    dx = axis(x, y, z, dx, true);
                    dz = axis(x + dx, y, z, dz, false);
                } else {
                    dz = axis(x, y, z, dz, false);
                    dx = axis(x, y, z + dz, dx, true);
                }
                return new double[]{dx, dz};
            }

            /** The part of a move along x ({@code alongX}) or z a body at these feet makes before a block side stops it. */
            private double axis(double x, double y, double z, double d, boolean alongX) {
                if (d == 0) return 0;
                double minX = x - FOOT, maxX = x + FOOT, minZ = z - FOOT, maxZ = z + FOOT;
                double minY = y + 1e-7, maxY = y + BODY_HEIGHT - 1e-7; // resting on a floor isn't touching it
                double lo = alongX ? (d > 0 ? maxX : minX + d) : (d > 0 ? maxZ : minZ + d);
                double hi = alongX ? (d > 0 ? maxX + d : minX) : (d > 0 ? maxZ + d : minZ);
                int bx0 = (int) Math.floor(alongX ? lo : minX), bx1 = (int) Math.floor((alongX ? hi : maxX) - 1e-9);
                int bz0 = (int) Math.floor(alongX ? minZ : lo), bz1 = (int) Math.floor((alongX ? maxZ : hi) - 1e-9);
                int by0 = (int) Math.floor(minY) - 1, by1 = (int) Math.floor(maxY); // a fence reaches 0.5 up
                for (int bx = bx0; bx <= bx1; bx++) {
                    for (int bz = bz0; bz <= bz1; bz++) {
                        for (int by = by0; by <= by1; by++) {
                            for (AABB b : at(bx, by, bz)) {
                                if (b.maxY <= minY || b.minY >= maxY) continue;
                                if (alongX) {
                                    if (b.maxZ <= minZ + 1e-7 || b.minZ >= maxZ - 1e-7) continue;
                                    if (d > 0 && b.minX >= maxX - 1e-7) d = Math.min(d, b.minX - maxX);
                                    else if (d < 0 && b.maxX <= minX + 1e-7) d = Math.max(d, b.maxX - minX);
                                } else {
                                    if (b.maxX <= minX + 1e-7 || b.minX >= maxX - 1e-7) continue;
                                    if (d > 0 && b.minZ >= maxZ - 1e-7) d = Math.min(d, b.minZ - maxZ);
                                    else if (d < 0 && b.maxZ <= minZ + 1e-7) d = Math.max(d, b.maxZ - minZ);
                                }
                            }
                        }
                    }
                }
                return d;
            }
        };
    }

    private static final AABB[] NO_BOXES = new AABB[0];

    private static AABB[] boxesAt(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return NO_BOXES;
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        if (shape.isEmpty()) return NO_BOXES;
        List<AABB> boxes = shape.toAabbs();
        AABB[] out = new AABB[boxes.size()];
        for (int i = 0; i < out.length; i++) out[i] = boxes.get(i).move(pos);
        return out;
    }

    /** The chunk is loaded and the block is inside the world border (the server refuses interactions outside it). */
    public static boolean loadedAndInside(Level level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos);
    }

    /** Whether any block in the 64 under (x, y, z) has a collision shape: nothing to land on means the void. */
    public static boolean groundUnder(Level level, double x, double y, double z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), top = (int) Math.floor(y);
        int bottom = Math.max(level.getMinY(), top - 64);
        for (int by = top; by >= bottom; by--) {
            m.set(bx, by, bz);
            if (!level.hasChunkAt(m)) return true; // unknown: don't call it the void
            if (!level.getBlockState(m).getCollisionShape(level, m).isEmpty()) return true;
        }
        return false;
    }

    /** Explosion resistance from which a block survives any crystal blast (obsidian is 1200, bedrock more). */
    private static final float BLAST_PROOF = 600;

    /**
     * Whether feet at {@code feet} stand in a 1×1 hole: blast-proof blocks on all four sides of the block the feet are
     * in. Only the part of the body above the rim is open to a crystal there, so even the best spot does little
     * through armour (about 3 against Protection IV netherite). The block the feet are in is read from just above
     * them, so a body lifted a little by a hit still counts as in the hole.
     */
    public static boolean inHole(Level level, Vec3 feet) {
        BlockPos at = BlockPos.containing(feet.x, feet.y + 0.01, feet.z);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState s = level.getBlockState(at.relative(d));
            if (s.isAir() || s.getBlock().getExplosionResistance() < BLAST_PROOF) return false;
        }
        return true;
    }
}
