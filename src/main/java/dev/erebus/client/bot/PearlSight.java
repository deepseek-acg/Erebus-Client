package dev.erebus.client.bot;

import dev.erebus.client.module.combat.Targets;
import dev.erebus.client.module.combat.crystal.Protection;
import dev.erebus.client.module.combat.crystal.ThreatSearch;
import dev.erebus.client.module.combat.crystal.ThreatWorld;
import dev.erebus.client.module.combat.pearl.LandingSpot;
import dev.erebus.client.module.combat.pearl.PearlAim;
import dev.erebus.client.module.combat.pearl.PearlAim.Throw;
import dev.erebus.client.module.combat.pearl.PearlPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.UseCooldown;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads for {@link PearlMoves} what only the game knows: {@link #look} gives the fight as it is this tick, and then it
 * answers what the world makes of a throw.
 */
public final class PearlSight implements PearlMoves.Ask {
    private static final double TICK_MS = 50;
    /** Ticks from wanting a throw to the click, as measured in the arena. */
    private static final int TURN = 3;
    /** Ticks after a hit in which the next one only counts for what it has more. */
    private static final int HURT_TICKS = 10;
    /** Long enough for the furthest spot {@link PearlMoves} asks for. */
    private static final int MAX_FLIGHT = 40;
    /** How far under us the floor is looked for: deeper, and no throw down gets there in time. */
    private static final double DEEP = 8;
    /** How far off something may be and still get in a pearl's way. */
    private static final double AROUND = 48;

    private final Minecraft mc = Minecraft.getInstance();
    private final ThreatWorld threats = new ThreatWorld();
    private final Air air = new Air();
    private @Nullable DamageSource hurtBy;
    private int hurtAt = Integer.MIN_VALUE / 2;

    // this tick's: read by look(), the rest when it is first asked for
    private LocalPlayer me;
    private Player foe;
    private PearlMoves.Scene scene;
    /** In ticks, there and back. */
    private double ping;
    private PearlAim.Thrower thrower;
    private @Nullable Protection armor;
    private Vec3 foeEye;
    private boolean asked;

    /**
     * This tick's fight, or null without an opponent in sight. To be called every tick, also when nothing will be
     * asked: our hurt time is counted here.
     *
     * @param foe  the opponent in the picture, or null while out of sight
     * @param gone ticks since the throw under way began, 0 when there is none
     */
    public PearlMoves.@Nullable Scene look(Picture picture, @Nullable Player foe, int gone) {
        LocalPlayer p = mc.player;
        if (p == null) return null;
        asked = false;
        int hurtLeft = hurtLeft(p);
        Picture.Me us = picture.me();
        Picture.Them them = picture.them();
        if (them == null || foe == null) return null;
        me = p;
        this.foe = foe;
        // the server adds the movement of our last move packet to the pearl's
        thrower = new PearlAim.Thrower(p.getEyePosition(), p.position().subtract(p.xo, p.yo, p.zo), p.onGround());
        armor = null;
        ping = us.ping() / TICK_MS;
        // with a throw under way the pearl is in hand, and its charge says nothing about the sword
        scene = new PearlMoves.Scene(gone > 0 ? 0 : us.charge(), them.charge(),
                Targets.weapon(foe.getMainHandItem()), us.feet(), us.velocity(), us.onGround(), floor(p),
                us.health() + us.absorption(), them.feet(), them.velocity(),
                Math.max(0, TURN - gone) + (int) Math.round(ping), hurtLeft, cooldown(p));
        air.begin(them);
        return scene;
    }

    /** Whether it had to work out a throw or a spot since the last {@link #look}, which is what takes time. */
    public boolean asked() {
        return asked;
    }

    /**
     * Ticks left of our hurt time. The game's own counter starts anew with every loss of health, also one within the
     * hurt time, and is cut short by every healed half heart. The server only names a new source of damage when a hit
     * counted in full, which is what starts it there.
     */
    private int hurtLeft(LocalPlayer p) {
        DamageSource by = p.getLastDamageSource();
        if (by != null && by != hurtBy) hurtAt = p.tickCount;
        hurtBy = by;
        return Math.clamp(hurtAt + HURT_TICKS - p.tickCount, 0, HURT_TICKS);
    }

    /** The height of the ground under us. */
    private static double floor(LocalPlayer p) {
        AABB body = p.getBoundingBox();
        return body.minY + Shapes.collide(Direction.Axis.Y, body,
                p.level().getBlockCollisions(null, body.expandTowards(0, -DEEP, 0)), -DEEP);
    }

    private static int cooldown(LocalPlayer p) {
        ItemStack pearl = Items.ENDER_PEARL.getDefaultInstance();
        UseCooldown whole = pearl.get(DataComponents.USE_COOLDOWN);
        return whole == null ? 0 : Math.round(p.getCooldowns().getCooldownPercent(pearl, 0) * whole.ticks());
    }

    @Override
    public @Nullable Throw to(Vec3 spot) {
        asked = true;
        return PearlAim.to(thrower, spot, me.getYRot(), away(), air, MAX_FLIGHT, this::safe);
    }

    @Override
    public @Nullable Throw down() {
        asked = true;
        return PearlAim.down(thrower, me.getYRot(), away(), scene.floor(), air, this::safe);
    }

    private boolean safe(Throw t) {
        return LandingSpot.of(me, t.lands()).why() == null;
    }

    /** The yaw with them straight behind us. */
    private float away() {
        Vec3 off = scene.me().subtract(scene.foe());
        return (float) (Mth.atan2(-off.x, off.z) * Mth.RAD_TO_DEG);
    }

    /** As the {@link Feet} ask for it. Standing crystals are in it. */
    @Override
    public float ready(Vec3 feet) {
        asked = true;
        if (armor == null) {
            armor = Protection.of(me, -1, false);
            foeEye = scene.foe().add(scene.foeVelocity().scale(ping)).add(0, foe.getEyeHeight(), 0);
            threats.begin(me.level(), foeEye, me);
        }
        AABB body = me.getBoundingBox().move(feet.subtract(me.position()));
        return ThreatSearch.ready(threats, foeEye, feet, body, armor, Feet.READY_LINES);
    }

    /**
     * What a pearl flies through: the blocks, water, and whoever is in the way, with the opponent going on as they
     * move now.
     */
    private final class Air implements PearlPhysics.World {
        private final List<Entity> others = new ArrayList<>();
        /** Where the opponent will be on each tick of a flight, as far as it was asked for. */
        private final List<AABB> foeBoxes = new ArrayList<>();
        private boolean listed, crystal;
        private AABB foeNow;
        private Vec3 foeMove;

        private void begin(Picture.Them them) {
            listed = false;
            foeBoxes.clear();
            foeNow = foe.getBoundingBox().move(them.feet().subtract(foe.position()));
            foeMove = them.velocity().multiply(1, 0, 1);
        }

        private List<Entity> others() {
            if (!listed) {
                listed = true;
                others.clear();
                for (Entity e : me.level().getEntities(me, me.getBoundingBox().inflate(AROUND))) {
                    if (e != foe && e.isAlive() && e.canBeHitByProjectile()) others.add(e);
                }
            }
            return others;
        }

        /** They were seen where the server had them, and it has the pearl only after the lead. */
        private AABB foeAt(int tick) {
            while (foeBoxes.size() <= tick) {
                AABB box = foeBoxes.isEmpty() ? foeNow : foeBoxes.getLast();
                for (int i = foeBoxes.isEmpty() ? scene.lead() : 1; i > 0; i--) box = step(box);
                foeBoxes.add(box);
            }
            return foeBoxes.get(tick);
        }

        /** A tick further. Who walks at us stops at us, and doesn't come out on the other side. */
        private AABB step(AABB box) {
            AABB next = box.move(foeMove);
            AABB body = me.getBoundingBox();
            boolean nearer = next.getCenter().distanceToSqr(body.getCenter())
                    < box.getCenter().distanceToSqr(body.getCenter());
            return nearer && next.intersects(body) ? box : next;
        }

        @Override
        public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
            crystal = false;
            Vec3 from = new Vec3(fx, fy, fz), to = new Vec3(tx, ty, tz);
            double length = from.distanceTo(to);
            if (length < 1e-9) return -1;
            BlockHitResult block = me.level().clipIncludingBorder(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            double first = block.getType() == HitResult.Type.MISS ? 2 : block.getLocation().distanceTo(from) / length;
            double margin = PearlPhysics.entityMargin(tick);
            double met = enters(from, to, foeAt(tick).inflate(margin));
            if (met >= 0) first = Math.min(first, met);
            for (Entity e : others()) {
                met = enters(from, to, e.getBoundingBox().inflate(margin));
                if (met < 0 || met >= first) continue;
                first = met;
                crystal = e instanceof EndCrystal;
            }
            // a pearl sets a crystal off, so that is no landing: pointless() ends the flight
            return first > 1 || crystal ? -1 : first;
        }

        private static double enters(Vec3 from, Vec3 to, AABB box) {
            return PearlPhysics.segmentBox(from.x, from.y, from.z, to.x - from.x, to.y - from.y, to.z - from.z,
                    box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
        }

        @Override
        public boolean water(double x, double y, double z) {
            return me.level().getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);
        }

        @Override
        public boolean pointless(double x, double y, double z, double vx, double vy, double vz) {
            return crystal;
        }
    }
}
