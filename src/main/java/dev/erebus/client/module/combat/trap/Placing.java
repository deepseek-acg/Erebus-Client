package dev.erebus.client.module.combat.trap;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.module.combat.AutoPot;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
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
    /** Points tried across each face, per side: odd, so the middle of the face is one of them. */
    private static final int GRID = 5;
    /**
     * How much the middle of a face counts against a shorter turn, in degrees per face width off the middle: a point at
     * the edge costs about 15 degrees of turn more than the middle.
     */
    private static final double OFF_CENTER_DEG = 30;
    /**
     * Degrees of turn a point is worth for every block it keeps clear of a walking opponent's body, up to
     * {@link #BODY_CLEAR}: a point their body is about to reach is covered a tick later, and the turn would have to go
     * after the next one, a degree or so further every tick.
     */
    private static final double BODY_DEG = 40, BODY_CLEAR = 0.5;
    /** Points tested at most per solve, cheapest first. */
    private static final int MAX_TRIES = 60;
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
     * other than a player or a hostile mob in front of a bucket (a horse, a villager), which would take the click.
     */
    public static BlockPos landing(LocalPlayer p, float yaw, float pitch, Kind kind) {
        return landing(p, yaw, pitch, kind, null);
    }

    /**
     * An opponent and the places their body will be over the next few ticks, which a view has to see past as well as
     * where they are now: a point their body is about to cover would stop working halfway through the turn.
     */
    public record Body(Entity entity, List<AABB> ahead) {
    }

    /** Like {@link #landing(LocalPlayer, float, float, Kind)}, with {@code body} also in the way where it will be. */
    public static BlockPos landing(LocalPlayer p, float yaw, float pitch, Kind kind, Body body) {
        HitResult crosshair = body == null ? Crosshair.predict(yaw, pitch)
                : Crosshair.predict(yaw, pitch, body.entity(), body.entity().getBoundingBox(), body.ahead());
        if (crosshair instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(b.getBlockPos()))) return null;
        if (kind == Kind.BLOCK) {
            if (!(crosshair instanceof BlockHitResult b) || b.getType() != HitResult.Type.BLOCK) return null;
            BlockPos pos = b.getBlockPos();
            return mc.level.getBlockState(pos).canBeReplaced() ? pos : pos.relative(b.getDirection());
        }
        // a player or a hostile mob passes the click on to the bucket; a villager, a horse or a frame would use it
        if (crosshair instanceof EntityHitResult e && !(e.getEntity() instanceof Player)
                && !(e.getEntity() instanceof Enemy)) return null;
        BlockHitResult ray = bucketRay(p, yaw, pitch, kind == Kind.SCOOP);
        if (ray.getType() != HitResult.Type.BLOCK) return null;
        BlockPos pos = ray.getBlockPos();
        if (kind == Kind.SCOOP) return pos;
        BlockState state = mc.level.getBlockState(pos);
        if (kind == Kind.WATER && state.getBlock() instanceof LiquidBlockContainer c
                && c.canPlaceLiquid(p, mc.level, pos, state, Fluids.WATER.getSource())) return pos;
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
     * A point to aim at whose click lands in {@code cell}, from points across the faces that could place there: the
     * faces of the blocks around it that look into it, and for a block, the cell's own replaceable block (a plant).
     * Scooping, points on the source's surface. Null when no point works.
     *
     * <p>Of the points that work, one needing a short turn and lying near the middle of its face wins: a point at the
     * edge stops working as soon as you or they move a little, and the turn would have to find another. A caller keeps
     * the point for the whole go (see {@link Hands#aimAndClick}), so the camera has one target to turn to. The points
     * are tried cheapest first, so a usual solve takes a handful of raycasts instead of hundreds.
     */
    public static Vec3 solve(LocalPlayer p, BlockPos cell, Kind kind) {
        return solve(p, cell, kind, null);
    }

    /** Like {@link #solve(LocalPlayer, BlockPos, Kind)}, with only points {@code body} won't cover soon. */
    public static Vec3 solve(LocalPlayer p, BlockPos cell, Kind kind, Body body) {
        Vec3 eye = p.getEyePosition();
        double reach = p.blockInteractionRange();
        List<Candidate> candidates = new java.util.ArrayList<>();
        for (Candidate c : points(cell, kind)) {
            if (c.point.distanceTo(eye) > reach - 0.05) continue;
            float[] view = Hands.viewTo(p, c.point);
            double cost = Hands.turnTo(p, view[0], view[1]) + OFF_CENTER_DEG * c.cost;
            if (body != null) cost += BODY_DEG * Math.max(0, BODY_CLEAR - clearance(c.point, body));
            candidates.add(new Candidate(c.point, cost));
        }
        candidates.sort(java.util.Comparator.comparingDouble(Candidate::cost));
        for (int i = 0; i < Math.min(MAX_TRIES, candidates.size()); i++) {
            Vec3 point = candidates.get(i).point;
            float[] view = Hands.viewTo(p, point);
            if (cell.equals(landing(p, view[0], view[1], kind, body))) return point;
        }
        return null;
    }

    /** How far a point is from the body, flat, at the nearest of its places now and over the next ticks. */
    private static double clearance(Vec3 point, Body body) {
        double least = flatGap(point, body.entity().getBoundingBox());
        for (AABB box : body.ahead()) least = Math.min(least, flatGap(point, box));
        return least;
    }

    private static double flatGap(Vec3 point, AABB box) {
        double dx = Math.max(0, Math.max(box.minX - point.x, point.x - box.maxX));
        double dz = Math.max(0, Math.max(box.minZ - point.z, point.z - box.maxZ));
        return Math.hypot(dx, dz);
    }

    /** A point on a face, and how far it is from the face's middle (0 to about 0.5), or later its whole cost. */
    private record Candidate(Vec3 point, double cost) {
    }

    /** Whether some point of the cell's surroundings is within block reach of your eyes at all. */
    public static boolean nearEnough(LocalPlayer p, BlockPos cell) {
        return p.getEyePosition().distanceTo(Vec3.atCenterOf(cell)) <= p.blockInteractionRange() + 0.9;
    }

    private static List<Candidate> points(BlockPos cell, Kind kind) {
        List<Candidate> out = new java.util.ArrayList<>();
        if (kind == Kind.SCOOP) {
            for (int i = 0; i < GRID; i++) {
                for (int j = 0; j < GRID; j++) {
                    out.add(new Candidate(new Vec3(cell.getX() + grid(i), cell.getY() + SOURCE_TOP,
                            cell.getZ() + grid(j)), offCenter(i, j)));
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
    private static void facePoints(AABB b, Direction face, List<Candidate> out) {
        for (int i = 0; i < GRID; i++) {
            for (int j = 0; j < GRID; j++) {
                double u = grid(i), v = grid(j);
                out.add(new Candidate(switch (face) {
                    case UP -> new Vec3(Mth.lerp(u, b.minX, b.maxX), b.maxY, Mth.lerp(v, b.minZ, b.maxZ));
                    case DOWN -> new Vec3(Mth.lerp(u, b.minX, b.maxX), b.minY, Mth.lerp(v, b.minZ, b.maxZ));
                    case NORTH -> new Vec3(Mth.lerp(u, b.minX, b.maxX), Mth.lerp(v, b.minY, b.maxY), b.minZ);
                    case SOUTH -> new Vec3(Mth.lerp(u, b.minX, b.maxX), Mth.lerp(v, b.minY, b.maxY), b.maxZ);
                    case WEST -> new Vec3(b.minX, Mth.lerp(u, b.minY, b.maxY), Mth.lerp(v, b.minZ, b.maxZ));
                    case EAST -> new Vec3(b.maxX, Mth.lerp(u, b.minY, b.maxY), Mth.lerp(v, b.minZ, b.maxZ));
                }, offCenter(i, j)));
            }
        }
    }

    private static double grid(int i) {
        return MARGIN + (1 - 2 * MARGIN) * i / (GRID - 1);
    }

    private static double offCenter(int i, int j) {
        return Math.hypot(grid(i) - 0.5, grid(j) - 0.5);
    }
}
