package dev.erebus.client.bot;

import dev.erebus.client.module.combat.Targets;
import dev.erebus.client.module.combat.crystal.KnockbackPrior;
import dev.erebus.client.module.combat.crystal.PlaceRules;
import dev.erebus.client.module.combat.crystal.Protection;
import dev.erebus.client.module.combat.crystal.ThreatSearch;
import dev.erebus.client.module.combat.crystal.ThreatWorld;
import dev.erebus.client.module.combat.pearl.LandingSpot;
import dev.erebus.client.module.combat.pearl.PearlAim;
import dev.erebus.client.module.combat.pearl.PearlAim.Throw;
import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.movement.FallHit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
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
    /** How far under a player the floor is looked for: deeper, and no throw down gets there in time. */
    private static final double DEEP = 8;
    /** How far over and under our feet the ground of a spot is looked for, and in what steps. */
    private static final double GROUND = 6, GROUND_STEP = 0.5;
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
    private final KnockWatch knock = new KnockWatch();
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
                Targets.weapon(foe.getMainHandItem()), us.feet(), us.velocity(), us.onGround(),
                floor(p, p.getBoundingBox()), us.health() + us.absorption(),
                FallHit.reduced(p, PearlPhysics.LANDING_DAMAGE), them.feet(), them.velocity(),
                floor(foe, foe.getBoundingBox().move(them.feet().subtract(foe.position()))),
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

    /** The height of the ground under a player whose body is there. */
    private static double floor(Player p, AABB body) {
        return body.minY + Shapes.collide(Direction.Axis.Y, body,
                p.level().getBlockCollisions(null, body.expandTowards(0, -DEEP, 0)), -DEEP);
    }

    /** Theirs in milliseconds, as the tab list has it. */
    private int ping(Player p) {
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(p.getUUID());
        return info == null ? 0 : info.getLatency();
    }

    private static int cooldown(LocalPlayer p) {
        ItemStack pearl = Items.ENDER_PEARL.getDefaultInstance();
        UseCooldown whole = pearl.get(DataComponents.USE_COOLDOWN);
        return whole == null ? 0 : Math.round(p.getCooldowns().getCooldownPercent(pearl, 0) * whole.ticks());
    }

    @Override
    public @Nullable Throw to(Vec3 spot) {
        asked = true;
        air.path.otherwise(false);
        return PearlAim.to(thrower, spot, me.getYRot(), away(), air, MAX_FLIGHT, this::safe);
    }

    @Override
    public @Nullable Throw down() {
        asked = true;
        // it passes somebody close, and there most of the pearls that ran into them did because they turned or stopped
        air.path.otherwise(true);
        return PearlAim.down(thrower, me.getYRot(), away(), scene.floor(), air, this::safe);
    }

    @Override
    public double ground(double x, double z) {
        Vec3 feet = me.position();
        // from whole heights, as a low tunnel only has room for a body right on its floor
        AABB there = me.getBoundingBox().move(x - feet.x, Math.floor(feet.y) - feet.y, z - feet.z);
        // under a roof the first places are inside blocks
        for (double up = GROUND; up >= -GROUND; up -= GROUND_STEP) {
            AABB body = there.move(0, up, 0);
            if (!me.level().noBlockCollision(me, body)) continue;
            double deep = -GROUND - up;
            double drop = Shapes.collide(Direction.Axis.Y, body,
                    me.level().getBlockCollisions(null, body.expandTowards(0, deep, 0)), deep);
            return drop <= deep + 1e-4 ? Double.NaN : body.minY + drop;
        }
        return Double.NaN;
    }

    /**
     * As {@link Toss.Check} has it. Only on a tick in which that throw was worked out again: whoever may be in the way
     * counts as they did for that.
     *
     * @param why what the throw is for
     */
    public boolean willDo(PearlMoves.Why why, Throw planned, float yaw, float pitch) {
        Throw real = PearlAim.real(thrower, yaw, pitch, planned, air, MAX_FLIGHT, this::safe);
        return real != null
                && (why != PearlMoves.Why.CLOSE || PearlMoves.highEnough(scene, floor(real.lands())));
    }

    @Override
    public double floor(Vec3 lands) {
        return LandingSpot.of(me, lands).floor();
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
     * What a pearl flies through: the blocks, water, and whoever is in the way, the opponent as {@link FoePath} has
     * them.
     */
    private final class Air implements PearlPhysics.World {
        private final List<Entity> others = new ArrayList<>();
        private boolean listed;
        /** The flight ended without a landing: at a crystal, or where the opponent may be and may not. */
        private boolean spoiled;
        private FoePath path;

        private void begin(Picture.Them them) {
            listed = false;
            path = new FoePath(foe.getBoundingBox().move(them.feet().subtract(foe.position())), them.velocity(),
                    scene.lead(), me.getBoundingBox());
            OurHit hit = OurHit.last(foe);
            if (hit == null) return;
            int pings = (int) Math.round(ping + ping(foe) / TICK_MS);
            if (!knock.unseen(hit.tick(), me.tickCount, them.onGround(), pings)) return;
            Vec3 before = them.onGround() ? Vec3.ZERO : them.velocity();
            float resistance = Protection.of(foe, -1, false).knockbackResistance();
            Vec3 knocked = KnockbackPrior.velocity(them.feet(), before, them.onGround(), hit.knock(), resistance, true,
                    true);
            path.knocked(knocked, them.onGround(), KnockWatch.firstMove(hit.tick(), me.tickCount, pings),
                    PlaceRules.floor(me.level()));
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

        @Override
        public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
            spoiled = false;
            Vec3 from = new Vec3(fx, fy, fz), to = new Vec3(tx, ty, tz);
            double length = from.distanceTo(to);
            if (length < 1e-9) return -1;
            BlockHitResult block = me.level().clipIncludingBorder(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            double first = block.getType() == HitResult.Type.MISS ? 2 : block.getLocation().distanceTo(from) / length;
            double margin = PearlPhysics.entityMargin(tick);
            double met = path.met(from, to, tick, margin);
            if (met >= 0 && met < first) {
                first = met;
                spoiled = path.inDoubt();
            }
            for (Entity e : others()) {
                AABB box = e.getBoundingBox().inflate(margin);
                // a crystal we start in counts as hit, to be on the safe side; the game would let the pearl out
                met = e instanceof EndCrystal ? FoePath.touches(from, to, box) : FoePath.enters(from, to, box);
                if (met < 0 || met >= first) continue;
                first = met;
                spoiled = e instanceof EndCrystal;
            }
            // a pearl sets a crystal off, so that is no landing either: pointless() ends the flight
            return first > 1 || spoiled ? -1 : first;
        }

        @Override
        public boolean water(double x, double y, double z) {
            return me.level().getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);
        }

        @Override
        public boolean pointless(double x, double y, double z, double vx, double vy, double vz) {
            return spoiled;
        }
    }
}
