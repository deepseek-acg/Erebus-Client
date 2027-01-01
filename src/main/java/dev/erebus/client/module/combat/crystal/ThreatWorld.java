package dev.erebus.client.module.combat.crystal;

import dev.erebus.client.util.ExplosionDamage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The client's world for {@link ThreatSearch}. Good for one search; {@link #begin} starts the next. */
public final class ThreatWorld implements ThreatSearch.World {
    /** How far from the attacker's eye anything can still be in the way of a block or a crystal: reach and a crystal. */
    private static final double NEAR = 8;

    private final Minecraft mc = Minecraft.getInstance();
    private final ExposureCache cache = new ExposureCache();
    private final List<AABB> bodies = new ArrayList<>(), blocking = new ArrayList<>();
    private final List<Vec3> crystals = new ArrayList<>();
    private Level level;
    private int ownRays;

    /** A search by somebody whose eye is at {@code eye} starts; {@code victim}'s own body is left out of the bodies. */
    public void begin(Level level, Vec3 eye, Entity victim) {
        this.level = level;
        cache.newTick();
        ownRays = 0;
        bodies.clear();
        blocking.clear();
        crystals.clear();
        for (Entity e : level.getEntities((Entity) null, new AABB(eye, eye).inflate(NEAR),
                e -> e != victim && !e.isRemoved() && !e.isSpectator())) {
            bodies.add(e.getBoundingBox());
            if (e.blocksBuilding) blocking.add(e.getBoundingBox());
            if (e instanceof EndCrystal) crystals.add(e.position());
        }
    }

    @Override
    public boolean base(BlockPos pos) {
        return PlaceRules.isBase(level.getBlockState(pos));
    }

    @Override
    public boolean air(BlockPos pos) {
        return level.getBlockState(pos).isAir();
    }

    @Override
    public int anchorCharge(BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.getBlock() instanceof RespawnAnchorBlock ? s.getValue(RespawnAnchorBlock.CHARGE) : -1;
    }

    @Override
    public boolean canHoldBlock(BlockPos pos) {
        return level.getBlockState(pos).canBeReplaced() && PlaceRules.loadedAndInside(level, pos);
    }

    @Override
    public boolean support(BlockPos pos) {
        return PlaceRules.clickableSolid(level.getBlockState(pos));
    }

    @Override
    public boolean bodyIn(AABB space, boolean onlyBlocking) {
        for (AABB body : onlyBlocking ? blocking : bodies) if (body.intersects(space)) return true;
        return false;
    }

    @Override
    public List<Vec3> crystals() {
        return crystals;
    }

    /** By dimension: the game's own value ({@code RESPAWN_ANCHOR_WORKS}) is never sent to clients. */
    @Override
    public boolean anchorsExplode() {
        return level.dimension() != Level.NETHER;
    }

    @Override
    public boolean sees(Vec3 eye, Vec3 point, @Nullable BlockPos target) {
        ownRays++;
        BlockHitResult hit = level.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE,
                mc.player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(target);
    }

    @Override
    public double exposure(Vec3 center, AABB box, @Nullable BlockPos extraSolid, @Nullable BlockPos ignoredSolid) {
        if (ignoredSolid == null) return cache.exposure(center, box, extraSolid);
        // the cache doesn't know about blocks that are gone by the time of the blast
        ownRays += ExposureCache.gridPoints(box);
        return ExplosionDamage.exposure(center, box, extraSolid, ignoredSolid);
    }

    @Override
    public int rays() {
        return cache.raysThisTick() + ownRays;
    }
}
