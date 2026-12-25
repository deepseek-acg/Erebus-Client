package dev.erebus.client.module.combat.trap;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.module.combat.AutoPot;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where a right-click lands, and a view that makes it land in a chosen cell, worked out with the game's own rules:
 * a block goes where the crosshair says (into a replaceable block it is on, else beside the face), a bucket by its own
 * ray, which passes through players but not through blocks.
 */
public final class Placing {
    private static final Minecraft mc = Minecraft.getInstance();
    /** Points tried across each face, per side. */
    private static final int GRID = 4;
    private static final double MARGIN = 0.15;
    /** How high a fluid source stands in its block. */
    private static final double SOURCE_TOP = 8 / 9.0;

    private Placing() {
    }

    /** What is being clicked with. */
    public enum Kind {
        /** A block, such as a cobweb. */
        BLOCK,
        /** A lava bucket. */
        LAVA,
        /** A water bucket. */
        WATER,
        /** An empty bucket, scooping a source up. */
        SCOOP
    }

    /**
     * Where a right-click with this view would put it (or, scooping, the source it would take), or null when it would
     * do nothing useful: nothing in reach, a block that takes right-clicks itself under the crosshair, or something
     * other than a player in front of a bucket (a horse, a villager), which would take the click instead.
     */
    public static BlockPos landing(LocalPlayer p, float yaw, float pitch, Kind kind) {
        HitResult crosshair = Crosshair.predict(yaw, pitch);
        if (crosshair instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(b.getBlockPos()))) return null;
        if (kind == Kind.BLOCK) {
            if (!(crosshair instanceof BlockHitResult b) || b.getType() != HitResult.Type.BLOCK) return null;
            BlockPos pos = b.getBlockPos();
            return mc.level.getBlockState(pos).canBeReplaced() ? pos : pos.relative(b.getDirection());
        }
        if (crosshair instanceof EntityHitResult e && !(e.getEntity() instanceof Player)) return null;
        BlockHitResult ray = bucketRay(p, yaw, pitch, kind == Kind.SCOOP);
        if (ray.getType() != HitResult.Type.BLOCK) return null;
        BlockPos pos = ray.getBlockPos();
        if (kind == Kind.SCOOP) return pos;
        BlockState state = mc.level.getBlockState(pos);
        if (kind == Kind.WATER && state.getBlock() instanceof LiquidBlockContainer c
                && c.canPlaceLiquid(p, mc.level, pos, state, Fluids.WATER)) return pos;
        return pos.relative(ray.getDirection());
    }

    /** The ray a bucket uses: block outlines, sources only when scooping, no entities, block reach. */
    public static BlockHitResult bucketRay(LocalPlayer p, float yaw, float pitch, boolean scoop) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.calculateViewVector(pitch, yaw).scale(p.blockInteractionRange()));
        return mc.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE,
                scoop ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE, p));
    }

    /**
     * The view nearest to the one you have whose click lands in {@code cell}, from points across the faces that could
     * place there: the faces of the blocks around it that look into it, and for a block, the cell's own replaceable
     * block (a plant). Scooping, points on the source's surface. Null when no point works.
     */
    public static float[] solve(LocalPlayer p, BlockPos cell, Kind kind) {
        Vec3 eye = p.getEyePosition();
        double reach = p.blockInteractionRange();
        float[] best = null;
        double bestCost = Double.MAX_VALUE;
        for (Vec3 point : points(cell, kind)) {
            if (point.distanceTo(eye) > reach - 0.05) continue;
            float[] view = Hands.viewTo(p, point);
            double cost = Hands.turnTo(p, view[0], view[1]);
            if (cost >= bestCost) continue;
            if (!cell.equals(landing(p, view[0], view[1], kind))) continue;
            best = view;
            bestCost = cost;
        }
        return best;
    }

    /** Whether some point of the cell's surroundings is within block reach of your eyes at all. */
    public static boolean nearEnough(LocalPlayer p, BlockPos cell) {
        return p.getEyePosition().distanceTo(Vec3.atCenterOf(cell)) <= p.blockInteractionRange() + 0.9;
    }

    private static List<Vec3> points(BlockPos cell, Kind kind) {
        List<Vec3> out = new java.util.ArrayList<>();
        if (kind == Kind.SCOOP) {
            for (int i = 0; i < GRID; i++) {
                for (int j = 0; j < GRID; j++) {
                    out.add(new Vec3(cell.getX() + grid(i), cell.getY() + SOURCE_TOP, cell.getZ() + grid(j)));
                }
            }
            return out;
        }
        BlockState own = mc.level.getBlockState(cell);
        if (kind == Kind.BLOCK && own.canBeReplaced() && !own.isAir()) {
            for (AABB box : outline(cell)) for (Direction d : Direction.values()) facePoints(box, d, out);
        }
        for (Direction d : Direction.values()) {
            BlockPos n = cell.relative(d);
            if (mc.level.getBlockState(n).isAir()) continue;
            for (AABB box : outline(n)) facePoints(box, d.getOpposite(), out);
        }
        return out;
    }

    private static List<AABB> outline(BlockPos pos) {
        VoxelShape shape = mc.level.getBlockState(pos).getShape(mc.level, pos);
        return shape.isEmpty() ? List.of() : shape.move(pos.getX(), pos.getY(), pos.getZ()).toAabbs();
    }

    /** Points across one face of a box, kept off its edges. */
    private static void facePoints(AABB b, Direction face, List<Vec3> out) {
        for (int i = 0; i < GRID; i++) {
            for (int j = 0; j < GRID; j++) {
                double u = grid(i), v = grid(j);
                out.add(switch (face) {
                    case UP -> new Vec3(Mth.lerp(u, b.minX, b.maxX), b.maxY, Mth.lerp(v, b.minZ, b.maxZ));
                    case DOWN -> new Vec3(Mth.lerp(u, b.minX, b.maxX), b.minY, Mth.lerp(v, b.minZ, b.maxZ));
                    case NORTH -> new Vec3(Mth.lerp(u, b.minX, b.maxX), Mth.lerp(v, b.minY, b.maxY), b.minZ);
                    case SOUTH -> new Vec3(Mth.lerp(u, b.minX, b.maxX), Mth.lerp(v, b.minY, b.maxY), b.maxZ);
                    case WEST -> new Vec3(b.minX, Mth.lerp(u, b.minY, b.maxY), Mth.lerp(v, b.minZ, b.maxZ));
                    case EAST -> new Vec3(b.maxX, Mth.lerp(u, b.minY, b.maxY), Mth.lerp(v, b.minZ, b.maxZ));
                });
            }
        }
    }

    private static double grid(int i) {
        return MARGIN + (1 - 2 * MARGIN) * i / (GRID - 1);
    }
}
