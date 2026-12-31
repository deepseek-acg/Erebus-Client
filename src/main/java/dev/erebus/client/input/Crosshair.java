package dev.erebus.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Predicts what the crosshair would hit for a given view, with the same raycast the game uses for the crosshair
 * (block outlines, no fluids, entities in front of blocks, block and entity reach), and finds a view that puts
 * the crosshair on a chosen block face.
 */
public final class Crosshair {
    private Crosshair() {
    }

    /** Which of the points that work to aim at. */
    public enum AimPoint {
        /** The point needing the smallest turn from where the crosshair is now. */
        NEAREST,
        /** The point closest to the middle of the face. */
        CENTER,
        /** Any point that works, picked at random. */
        RANDOM
    }

    /** The view a target is reached with, and where on the block the crosshair lands. */
    public record Aim(float yaw, float pitch, Vec3 point) {
    }

    /** What the game's crosshair raycast would hit with the player looking at (yaw, pitch). */
    public static HitResult predict(float yaw, float pitch) {
        return predict(yaw, pitch, null, null);
    }

    /**
     * Like {@link #predict(float, float)}, with {@code mover} taken at {@code moverAt} instead of where it is now: for a
     * view used a few ticks from now, by when a knocked-up opponent has left the block they stood on. A null box leaves
     * the mover out altogether.
     */
    public static HitResult predict(float yaw, float pitch, net.minecraft.world.entity.Entity mover, AABB moverAt) {
        return predict(yaw, pitch, mover, moverAt, null);
    }

    /**
     * Like {@link #predict(float, float, net.minecraft.world.entity.Entity, AABB)}, with every box in {@code blockers}
     * also treated as the mover's body: Crystal Aura passes the target's boxes around the click's arrival so a view is
     * not solved through a body the server may still have there.
     */
    public static HitResult predict(float yaw, float pitch, net.minecraft.world.entity.Entity mover, AABB moverAt,
                                    List<AABB> blockers) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        double blockRange = p.blockInteractionRange();
        double entityRange = p.entityInteractionRange();
        double g = Math.max(blockRange, entityRange);
        double h = g * g;
        Vec3 eye = p.getEyePosition(1f);
        // the game's own (Entity.getViewVector): Vec3.directionFromRotation reads its sine table half a turn further
        // on, and with the crosshair at the very edge of a face the two can land on different ones
        Vec3 view = p.calculateViewVector(pitch, yaw);
        BlockHitResult blocks = p.level().clip(new ClipContext(eye, eye.add(view.scale(g)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        double blockDist = blocks.getLocation().distanceToSqr(eye);
        if (blocks.getType() != HitResult.Type.MISS) {
            h = blockDist;
            g = Math.sqrt(blockDist);
        }
        Vec3 end = eye.add(view.scale(g));
        AABB box = p.getBoundingBox().expandTowards(view.scale(g)).inflate(1.0);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(p, eye, end, box,
                mover == null ? EntitySelector.CAN_BE_PICKED : EntitySelector.CAN_BE_PICKED.and(e -> e != mover), h);
        if (mover != null && mover.isAlive() && mover.isPickable()) {
            // the mover at its predicted place, picked the way the game picks it: a box the eye is inside of is hit at
            // the eye (a clip has no entry point from inside), everything else where the ray meets the box
            double pick = mover.getPickRadius();
            if (moverAt != null) entity = nearestBox(entity, eye, end, mover, moverAt.inflate(pick));
            if (blockers != null) {
                for (AABB block : blockers) entity = nearestBox(entity, eye, end, mover, block.inflate(pick));
            }
        }
        if (entity != null && entity.getLocation().distanceToSqr(eye) < blockDist) {
            return entity.getLocation().closerThan(eye, entityRange) ? entity : BlockHitResult.miss(entity.getLocation(), Direction.UP, BlockPos.containing(entity.getLocation()));
        }
        return blocks.getLocation().closerThan(eye, blockRange) ? blocks
                : BlockHitResult.miss(blocks.getLocation(), Direction.UP, BlockPos.containing(blocks.getLocation()));
    }

    /** The nearer of {@code current} and where the ray first meets {@code box}, as an entity hit on {@code mover}. */
    private static EntityHitResult nearestBox(EntityHitResult current, Vec3 eye, Vec3 end,
                                              net.minecraft.world.entity.Entity mover, AABB box) {
        if (box.contains(eye)) return new EntityHitResult(mover, eye); // nothing can be nearer than the eye itself
        java.util.Optional<Vec3> at = box.clip(eye, end);
        if (at.isPresent() && (current == null || at.get().distanceToSqr(eye) < current.getLocation().distanceToSqr(eye))) {
            return new EntityHitResult(mover, at.get());
        }
        return current;
    }

    /** True if the crosshair with this view would land on {@code pos} (on {@code face}, when given). */
    public static boolean hits(float yaw, float pitch, BlockPos pos, Direction face) {
        return hits(predict(yaw, pitch), pos, face);
    }

    public static boolean hits(HitResult hit, BlockPos pos, Direction face) {
        return hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && b.getBlockPos().equals(pos)
                && (face == null || b.getDirection() == face);
    }

    /** Where the crosshair is now. */
    public static HitResult current() {
        LocalPlayer p = Minecraft.getInstance().player;
        return predict(p.getYRot(), p.getXRot());
    }

    /**
     * A view that puts the crosshair on {@code face} of the block at {@code pos} (any face when null), checked with
     * the game's own raycast so nothing in the way (snow, plants, berry bushes, item frames, crystals...) takes
     * the click. Of all the views that work, the one closest to where the player looks now. Null if none does.
     */
    public static Aim solve(BlockPos pos, Direction face) {
        return solve(pos, face, AimPoint.NEAREST, 0.12);
    }

    /**
     * Like {@link #solve(BlockPos, Direction)}, choosing among the working points with {@code mode} and keeping
     * {@code margin} (0..0.45, as a fraction of the face) away from its edges.
     */
    public static Aim solve(BlockPos pos, Direction face, AimPoint mode, double margin) {
        return solve(pos, face, mode, margin, 0);
    }

    /**
     * Like {@link #solve(BlockPos, Direction, AimPoint, double)}, but aimed {@code lift} blocks above the point on the
     * face (only meaningful for {@link Direction#UP}). The ray still lands on the block, while a crystal standing on it
     * takes the ray first: one view places the block, places the crystal on it and then hits that crystal, so the
     * camera never turns between them. The hit is still checked against the face, so a point that would miss it is
     * never handed out.
     */
    public static Aim solve(BlockPos pos, Direction face, AimPoint mode, double margin, double lift) {
        return solve(pos, face, mode, margin, lift, null);
    }

    /**
     * Like {@link #solve(BlockPos, Direction, AimPoint, double, double)}, with {@code extraSolid} treated as a solid
     * block as well: a view whose ray would cross it is not handed out. Used before a shield goes down, so the block
     * that is about to be placed can't take away the last view of the anchor it has to detonate.
     */
    public static Aim solve(BlockPos pos, Direction face, AimPoint mode, double margin, double lift, BlockPos extraSolid) {
        return solve(pos, face, mode, margin, lift, extraSolid, null, null);
    }

    /** Like {@link #solve(BlockPos, Direction, AimPoint, double, double, BlockPos)}, with {@code mover} taken at {@code moverAt}. */
    public static Aim solve(BlockPos pos, Direction face, AimPoint mode, double margin, double lift, BlockPos extraSolid,
                            net.minecraft.world.entity.Entity mover, AABB moverAt) {
        return solve(pos, face, mode, margin, lift, extraSolid, mover, moverAt, null);
    }

    /**
     * Like {@link #solve(BlockPos, Direction, AimPoint, double, double, BlockPos, net.minecraft.world.entity.Entity, AABB)},
     * with every box in {@code blockers} treated as the mover's body too.
     */
    public static Aim solve(BlockPos pos, Direction face, AimPoint mode, double margin, double lift, BlockPos extraSolid,
                            net.minecraft.world.entity.Entity mover, AABB moverAt, List<AABB> blockers) {
        margin = Math.max(0.02, Math.min(0.45, margin));
        java.util.List<Aim> valid = mode == AimPoint.RANDOM ? new java.util.ArrayList<>() : null;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        BlockState state = p.level().getBlockState(pos);
        VoxelShape shape = state.getShape(p.level(), pos);
        List<AABB> boxes = shape.isEmpty() ? List.of(new AABB(0, 0, 0, 1, 1, 1)) : shape.toAabbs();
        Vec3 eye = p.getEyePosition(1f);
        AABB extra = extraSolid == null ? null : new AABB(extraSolid);
        float curYaw = p.getYRot(), curPitch = p.getXRot();
        Aim best = null;
        double bestCost = Double.MAX_VALUE;
        for (AABB local : boxes) {
            AABB b = local.move(pos);
            for (Direction d : Direction.values()) {
                if (face != null && d != face) continue;
                // only faces turned towards the eye can be hit
                double plane = switch (d) {
                    case DOWN -> b.minY;
                    case UP -> b.maxY;
                    case NORTH -> b.minZ;
                    case SOUTH -> b.maxZ;
                    case WEST -> b.minX;
                    case EAST -> b.maxX;
                };
                double eyeSide = switch (d.getAxis()) {
                    case X -> eye.x;
                    case Y -> eye.y;
                    case Z -> eye.z;
                };
                if ((d.getAxisDirection() == Direction.AxisDirection.POSITIVE) ? eyeSide <= plane : eyeSide >= plane) continue;
                for (int i = 0; i < 5; i++) {
                    for (int j = 0; j < 5; j++) {
                        double u = margin + (1 - 2 * margin) * i / 4.0, v = margin + (1 - 2 * margin) * j / 4.0;
                        Vec3 pt = switch (d.getAxis()) {
                            case X -> new Vec3(plane, Mth.lerp(u, b.minY, b.maxY), Mth.lerp(v, b.minZ, b.maxZ));
                            case Y -> new Vec3(Mth.lerp(u, b.minX, b.maxX), plane, Mth.lerp(v, b.minZ, b.maxZ));
                            case Z -> new Vec3(Mth.lerp(u, b.minX, b.maxX), Mth.lerp(v, b.minY, b.maxY), plane);
                        };
                        // the lift is a nudge up a block's top face, where a crystal's box starts; any other face is
                        // left as it is, so a caller can never be handed a view that misses by aiming off the face
                        Vec3 aimAt = d == Direction.UP && lift != 0 ? pt.add(0, lift, 0) : pt;
                        Vec3 to = aimAt.subtract(eye);
                        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
                        float pitch = (float) Math.toDegrees(-Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)));
                        double cost = mode == AimPoint.CENTER ? Math.hypot(u - 0.5, v - 0.5) * 100 + Math.hypot(Mth.wrapDegrees(yaw - curYaw), pitch - curPitch) * 0.01
                                : Math.hypot(Mth.wrapDegrees(yaw - curYaw), pitch - curPitch);
                        if (valid == null && cost >= bestCost) continue;
                        // pull the view onto the nearest whole-yaw step the camera can reach from here
                        float qYaw = curYaw + quantize(Mth.wrapDegrees(yaw - curYaw));
                        float qPitch = Math.clamp(curPitch + quantize(pitch - curPitch), -90f, 90f);
                        HitResult hit = predict(qYaw, qPitch, mover, moverAt, blockers);
                        if (!hits(hit, pos, face == null ? null : d)) continue;
                        // the view the click would actually be made from, up to where it lands: a block that only
                        // grazes the last view would still take that click
                        if (extra != null && hit instanceof BlockHitResult blockHit && extra.clip(eye, blockHit.getLocation()).isPresent()) continue;
                        if (valid != null) {
                            valid.add(new Aim(qYaw, qPitch, aimAt));
                            continue;
                        }
                        best = new Aim(qYaw, qPitch, aimAt);
                        bestCost = cost;
                    }
                }
            }
        }
        if (valid != null) return valid.isEmpty() ? null : valid.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(valid.size()));
        return best;
    }

    /**
     * What a spot's point costs for being near the edge of the face, in degrees of turn for a whole block, and how far
     * from the middle (in blocks) it may be for free. The very nearest point is always on the near edge: a turn to it
     * brakes there, right where the crosshair first reaches the block, and the next step takes the crosshair off it
     * again. A person's clicks sit about a third of a block from the middle.
     */
    private static final double INNER_COST = 25;
    private static final double INNER_FREE = 0.25;

    /**
     * A view a crystal spot is worked from, start to finish: 5×5 points on the top face of {@code pointsOn} (the base,
     * the block under a fresh block's cell, or a replaceable block's outline), lifted by {@code lift} and quantised to
     * whole mouse counts from the current view. A view is handed out only when all of these hold:
     * <ol>
     *   <li>the game's crosshair raycast lands on {@code standing} when it is given, otherwise on {@code clickBlock}
     *   ({@code clickFace} when given), so nothing else (the opponent, another crystal) takes the click;</li>
     *   <li>a block-only outline clip within block reach lands on {@code clickBlock}: the same view still places once
     *   the crystal standing there is gone (for a fresh block, it then lands on the new block, which any face of
     *   takes a crystal);</li>
     *   <li>the ray enters the box of a crystal standing on {@code base} within entity reach (less 0.05), so a crystal
     *   that appears there is hit from this view too.</li>
     * </ol>
     * Chosen among the accepted ones by {@code mode}; null when none is. Game thread only (it raycasts the level).
     */
    public static Aim solveSpot(BlockPos base, BlockPos pointsOn, BlockPos clickBlock, Direction clickFace,
                                net.minecraft.world.entity.Entity standing, AimPoint mode, double margin, double lift) {
        return solveSpot(base, pointsOn, clickBlock, clickFace, standing, mode, margin, lift, null, null);
    }

    /**
     * Like {@link #solveSpot(BlockPos, BlockPos, BlockPos, Direction, net.minecraft.world.entity.Entity, AimPoint, double,
     * double)}, with check (1) made with {@code mover} at {@code moverAt}: the opponent where they'll be at the click.
     */
    public static Aim solveSpot(BlockPos base, BlockPos pointsOn, BlockPos clickBlock, Direction clickFace,
                                net.minecraft.world.entity.Entity standing, AimPoint mode, double margin, double lift,
                                net.minecraft.world.entity.Entity mover, AABB moverAt) {
        return solveSpot(base, pointsOn, clickBlock, clickFace, standing, mode, margin, lift, mover, moverAt, null);
    }

    /**
     * Like {@link #solveSpot(BlockPos, BlockPos, BlockPos, Direction, net.minecraft.world.entity.Entity, AimPoint, double,
     * double, net.minecraft.world.entity.Entity, AABB)}, with every box in {@code blockers} treated as the mover's body
     * too. Crystal Aura passes all of the target's predicted positions around the click's arrival, so a base behind them
     * does not get a view just because the predicted body at one instant sits to the side of the ray.
     */
    public static Aim solveSpot(BlockPos base, BlockPos pointsOn, BlockPos clickBlock, Direction clickFace,
                                net.minecraft.world.entity.Entity standing, AimPoint mode, double margin, double lift,
                                net.minecraft.world.entity.Entity mover, AABB moverAt, List<AABB> blockers) {
        margin = Math.max(0.02, Math.min(0.45, margin));
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return null;
        Vec3 eye = p.getEyePosition(1f);
        BlockState state = p.level().getBlockState(pointsOn);
        VoxelShape shape = state.getShape(p.level(), pointsOn);
        // the face is the top of the outline: a full block's top, or a snow layer's or a slab's
        AABB top = shape.isEmpty() ? new AABB(pointsOn) : shape.bounds().move(pointsOn);
        double plane = top.maxY;
        if (eye.y <= plane) return null; // the top face isn't turned towards the eye: no ray lands on it
        double blockRange = p.blockInteractionRange();
        double entityReach = p.entityInteractionRange() - 0.05;
        AABB crystal = new AABB(base.getX() - 0.5, base.getY() + 1, base.getZ() - 0.5, base.getX() + 1.5, base.getY() + 3, base.getZ() + 1.5);
        float curYaw = p.getYRot(), curPitch = p.getXRot();
        java.util.List<Aim> valid = mode == AimPoint.RANDOM ? new java.util.ArrayList<>() : null;
        Aim best = null;
        double bestCost = Double.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 5; j++) {
                double u = margin + (1 - 2 * margin) * i / 4.0, v = margin + (1 - 2 * margin) * j / 4.0;
                Vec3 aimAt = new Vec3(Mth.lerp(u, top.minX, top.maxX), plane + lift, Mth.lerp(v, top.minZ, top.maxZ));
                Vec3 to = aimAt.subtract(eye);
                float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
                float pitch = (float) Math.toDegrees(-Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)));
                double turn = Math.hypot(Mth.wrapDegrees(yaw - curYaw), pitch - curPitch);
                double off = Math.hypot(u - 0.5, v - 0.5);
                double cost = mode == AimPoint.CENTER ? off * 100 + turn * 0.01
                        : turn + INNER_COST * Math.max(0, off - INNER_FREE);
                if (valid == null && cost >= bestCost) continue; // the raycasts below are the expensive part
                // the view the camera can actually reach from here: a whole number of mouse counts away
                float qYaw = curYaw + quantize(Mth.wrapDegrees(yaw - curYaw));
                float qPitch = Math.clamp(curPitch + quantize(pitch - curPitch), -90f, 90f);
                Vec3 dir = Vec3.directionFromRotation(qPitch, qYaw);
                // (1) what the crosshair would click at the click (the mover where it will be by then)
                HitResult hit = predict(qYaw, qPitch, mover, moverAt, blockers);
                if (standing != null ? !hits(hit, standing) : !hits(hit, clickBlock, clickFace)) continue;
                // (2) what it would click with no entity in the way: the next placement from this same view
                if (standing != null) {
                    BlockHitResult blocks = p.level().clip(new ClipContext(eye, eye.add(dir.scale(blockRange)),
                            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
                    if (!hits(blocks, clickBlock, clickFace)) continue;
                }
                // (3) a crystal on the base is met within entity reach (a box around the eye is met at once)
                if (!crystal.contains(eye)) {
                    java.util.Optional<Vec3> entry = crystal.clip(eye, eye.add(dir.scale(entityReach)));
                    if (entry.isEmpty()) continue;
                }
                Aim a = new Aim(qYaw, qPitch, aimAt);
                if (valid != null) {
                    valid.add(a);
                    continue;
                }
                best = a;
                bestCost = cost;
            }
        }
        if (valid != null) return valid.isEmpty() ? null : valid.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(valid.size()));
        return best;
    }

    /**
     * Whether a view on {@code base} still works for the crystal cycle from the current eye, with or without the
     * crystal standing there: the blocks-only ray hits the base and a crystal on it would be met within entity reach
     * (the same two checks as {@link #solveSpot}'s cycle view). Used while a click is in flight, when the next click is
     * the break of the crystal about to appear on that base.
     */
    public static boolean baseViewLands(BlockPos base, float yaw, float pitch) {
        if (!blocksHit(yaw, pitch, base, null)) return false;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return false;
        Vec3 eye = p.getEyePosition(1f);
        AABB crystal = new AABB(base.getX() - 0.5, base.getY() + 1, base.getZ() - 0.5, base.getX() + 1.5, base.getY() + 3, base.getZ() + 1.5);
        if (crystal.contains(eye)) return true;
        Vec3 dir = Vec3.directionFromRotation(pitch, yaw);
        return crystal.clip(eye, eye.add(dir.scale(p.entityInteractionRange() - 0.05))).isPresent();
    }

    /**
     * Whether the blocks-only ray along this view hits {@code pos} (on {@code face}, when given), ignoring entities: the
     * click that waits behind a crystal on the same base, or the base a crystal is about to be placed on.
     */
    public static boolean blocksHit(float yaw, float pitch, BlockPos pos, Direction face) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return false;
        Vec3 eye = p.getEyePosition(1f);
        Vec3 dir = Vec3.directionFromRotation(pitch, yaw);
        HitResult blocks = p.level().clip(new ClipContext(eye, eye.add(dir.scale(p.blockInteractionRange())),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        return hits(blocks, pos, face);
    }

    /** True if this hit is on {@code entity}. */
    public static boolean hits(HitResult hit, net.minecraft.world.entity.Entity entity) {
        return hit instanceof EntityHitResult e && e.getEntity() == entity;
    }

    /**
     * A view that puts the crosshair on {@code entity}, checked with the game's raycast (so a block or another
     * entity in front doesn't take the hit, and it's within entity reach). Null if none does.
     */
    public static Aim solve(net.minecraft.world.entity.Entity entity, AimPoint mode) {
        LocalPlayer p = Minecraft.getInstance().player;
        AABB b = entity.getBoundingBox();
        Vec3 eye = p.getEyePosition(1f);
        float curYaw = p.getYRot(), curPitch = p.getXRot();
        java.util.List<Aim> valid = mode == AimPoint.RANDOM ? new java.util.ArrayList<>() : null;
        Aim best = null;
        double bestCost = Double.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                for (int k = 0; k < 3; k++) {
                    double u = 0.2 + 0.3 * i, v = 0.2 + 0.3 * j, w = 0.2 + 0.3 * k;
                    Vec3 pt = new Vec3(Mth.lerp(u, b.minX, b.maxX), Mth.lerp(v, b.minY, b.maxY), Mth.lerp(w, b.minZ, b.maxZ));
                    Vec3 to = pt.subtract(eye);
                    float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
                    float pitch = (float) Math.toDegrees(-Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)));
                    double turn = Math.hypot(Mth.wrapDegrees(yaw - curYaw), pitch - curPitch);
                    double cost = mode == AimPoint.CENTER ? Math.abs(u - 0.5) + Math.abs(v - 0.5) + Math.abs(w - 0.5) + turn * 0.001 : turn;
                    if (valid == null && cost >= bestCost) continue;
                    float qYaw = curYaw + quantize(Mth.wrapDegrees(yaw - curYaw));
                    float qPitch = Math.clamp(curPitch + quantize(pitch - curPitch), -90f, 90f);
                    if (!hits(predict(qYaw, qPitch), entity)) continue;
                    if (valid != null) {
                        valid.add(new Aim(qYaw, qPitch, pt));
                        continue;
                    }
                    best = new Aim(qYaw, qPitch, pt);
                    bestCost = cost;
                }
            }
        }
        if (valid != null) return valid.isEmpty() ? null : valid.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(valid.size()));
        return best;
    }

    /**
     * The view that looks straight at {@code point} from the player's eyes. Cheap, with no raycast: for comparing the
     * player's own mouse movement with where a click would go.
     */
    public static Aim viewTo(Vec3 point) {
        return viewTo(Minecraft.getInstance().player.getEyePosition(1f), point);
    }

    /** The view from {@code eye} to {@code point}. */
    public static Aim viewTo(Vec3 eye, Vec3 point) {
        Vec3 to = point.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) Math.toDegrees(-Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)));
        return new Aim(yaw, pitch, point);
    }

    /** Degrees the camera has to turn to look at {@code point}. */
    public static double turnTo(Vec3 point) {
        LocalPlayer p = Minecraft.getInstance().player;
        Vec3 to = point.subtract(p.getEyePosition(1f));
        return turnTo(to.x, to.y, to.z, p.getYRot(), p.getXRot());
    }

    /**
     * Degrees the camera has to turn to look at this point, without building a vector for it: a spot search calls
     * this once per block it looks at, so hundreds of times a tick.
     */
    public static double turnTo(double x, double y, double z) {
        LocalPlayer p = Minecraft.getInstance().player;
        Vec3 eye = p.getEyePosition(1f);
        return turnTo(x - eye.x, y - eye.y, z - eye.z, p.getYRot(), p.getXRot());
    }

    private static double turnTo(double dx, double dy, double dz, float curYaw, float curPitch) {
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        return Math.hypot(Mth.wrapDegrees(yaw - curYaw), pitch - curPitch);
    }

    /** Rounds a turn to whole mouse counts, which is the only kind of turn the camera can make. */
    private static float quantize(float degrees) {
        double step = MouseSim.degreesPerCount();
        return (float) (Math.rint(degrees / step) * step);
    }
}
