package dev.erebus.client.module.combat.bow;

import dev.erebus.client.module.combat.bow.InputGuess.Keys;
import dev.erebus.client.module.combat.bow.MotionTrack.Sample;
import dev.erebus.client.module.combat.crystal.FlightModel;
import dev.erebus.client.module.combat.crystal.Latency;
import dev.erebus.client.module.combat.crystal.PlaceRules;
import dev.erebus.client.module.combat.crystal.TargetTrack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * Feeds the bow prediction from the world: for each opponent near enough to shoot at, the server-side positions
 * ({@link TargetTrack#serverFeet()}, the interpolation target), the keys those moves imply ({@link InputGuess}) and
 * the habits they build up ({@link Habits}); on request, the weighted futures ({@link Futures}) and the aim that hits
 * the most of them ({@link Intercept}), with the arrow spawning at the shooter's eye − 0.1, the shooter's own motion
 * added and the lead stretched by our round trip. Game thread only.
 */
public final class BowAim {
    /** Ticks a target may go unseen before its history and habits are forgotten. */
    private static final int FORGET_TICKS = 100;
    /**
     * Two moves are needed to know the velocity carried into a third, so keys exist from the third sample (and the
     * third arrival) on.
     */
    private static final int MIN_SAMPLES = 3;
    /** Longest future rolled out: past 3 s the guesses say nothing and the roll-out only costs. */
    private static final int MAX_HORIZON = 60;
    /** Ticks added to distance / speed for the flight estimate, since drag makes the real flight longer. */
    private static final int FLIGHT_SLACK = 3;
    /** Ticks rolled out past the estimated arrival, so a slightly late arrow still has a body to meet. */
    private static final int HORIZON_SLACK = 2;
    /**
     * A player's position comes every second tick, so a tick without one is normal; with none for longer than this
     * they are standing still and the still ticks are recorded, or the keys would never be seen to stop.
     */
    private static final int STILL_TICKS = 3;
    /** The arrow leaves 0.1 below the eye (MC AbstractArrow's owner constructor). */
    private static final double SPAWN_DROP = 0.1;

    /** Players learned from at most, nearest first (see {@link #nearest}). */
    private static final int MAX_TRACKED = 8;

    /** Ticks a solved aim is still held against: past this a fresh draw starts clean. */
    static final int HOLD_TICKS = 3;

    /** One opponent's history and the last solve for it. */
    private static final class Tracked {
        final TargetTrack track;
        final MotionTrack motion = new MotionTrack();
        final Habits habits;
        int seen;
        int solvedAt = Integer.MIN_VALUE;
        double solvedSpeed;
        int solvedDelay;
        Intercept.Result result;
        /** The aim last returned for this target and the tick it was solved, for the hold in Intercept. */
        double[] lastAim;
        int lastAimAt = Integer.MIN_VALUE;
        List<Futures.Path> paths = List.of();

        Tracked(LivingEntity e, double trust) {
            track = new TargetTrack(e);
            habits = new Habits(trust);
        }
    }

    private final Map<Integer, Tracked> tracked = new HashMap<>();
    private final Latency latency = new Latency();
    /** A player's speed attribute with nothing on it, and the id of what sprinting adds. */
    private static final double BASE_SPEED = 0.1;
    private static final Identifier SPRINT_MODIFIER = Identifier.withDefaultNamespace("sprinting");

    private double trust;
    private int now;
    private Level level;
    /** This tick's floor; it memoises block shapes, so it is rebuilt every tick. */
    private FlightModel.Floor floor;

    /** @param trust 0..1, how far learned habits outweigh the neutral priors */
    public BowAim(double trust) {
        this.trust = trust;
    }

    /** Changes the habit trust live, for every target, without losing what was learned. */
    public void setTrust(double trust) {
        this.trust = trust;
        for (Tracked t : tracked.values()) t.habits.setTrust(trust);
    }

    /** Forgets every target, the level and the latency: after leaving a world nothing of it may be kept. */
    public void clear() {
        tracked.clear();
        level = null;
        floor = null;
        latency.reset();
    }

    /**
     * Once per client tick: updates the track, key guesses and habits of each of {@code near}, and forgets the ones
     * not seen for 100 ticks. {@code now} is the caller's tick counter.
     */
    public void tick(Iterable<? extends LivingEntity> near, int now) {
        this.now = now;
        floor = null;
        seedLatency();
        for (LivingEntity e : near) {
            if (e.level() != level) {
                tracked.clear(); // ids are per level, and the old level's tracks mean nothing here
                level = e.level();
            }
            Tracked t = tracked.get(e.getId());
            if (t == null || t.track.entity() != e) {
                t = new Tracked(e, trust);
                tracked.put(e.getId(), t);
            }
            t.track.update(now, latency);
            t.seen = now;
            record(t, e);
        }
        tracked.values().removeIf(t -> now - t.seen > FORGET_TICKS || t.track.entity().isRemoved());
    }

    /**
     * The players worth learning from: the {@link #MAX_TRACKED} nearest of {@code candidates} within {@code range}
     * blocks, nearest first. Habits take many seconds to learn, so they are learned whatever the shooter holds; the
     * cap keeps that per-tick cost bounded in a crowded fight.
     */
    public static <T> List<T> nearest(Collection<T> candidates, ToDoubleFunction<? super T> distanceSq,
                                      double range) {
        List<T> in = new ArrayList<>();
        for (T c : candidates) if (distanceSq.applyAsDouble(c) <= range * range) in.add(c);
        in.sort(Comparator.comparingDouble(distanceSq));
        return in.size() > MAX_TRACKED ? new ArrayList<>(in.subList(0, MAX_TRACKED)) : in;
    }

    /**
     * The shot at {@code t} from a shooter whose eye is at {@code eye}, launching at {@code speed} blocks a tick while
     * moving by {@code shooterMotion} a tick (y only when airborne, as the caller passes it). Cached for the client
     * tick and target, since the inputs only change per tick. {@code launchDelay} is the ticks from this solve to the
     * shot leaving, beyond the round trip: a release is sent before the tick's rotation, so the server shoots from the
     * previous tick's rotation (2 ticks), while a use packet carries its own rotation (1 tick); it is added to the
     * lead. Null when {@code t} has not been tracked long enough (under 3 samples) or no candidate aim is reachable.
     */
    public Intercept.Result solve(LivingEntity t, Vec3 eye, double speed, Vec3 shooterMotion, int launchDelay) {
        Tracked tr = tracked.get(t.getId());
        if (tr == null || tr.track.entity() != t || tr.motion.size() < MIN_SAMPLES) return null;
        if (tr.solvedAt == now && tr.solvedSpeed == speed && tr.solvedDelay == launchDelay) return tr.result;
        Sample c = tr.motion.arrival(0);
        // the newest sample may be a tick old while the next position is on its way: it is where the paths start, so
        // that tick is lead like the round trip
        int lead = lead((int) Math.round(latency.rtt()), now - c.tick(), launchDelay);
        double sx = eye.x, sy = eye.y - SPAWN_DROP, sz = eye.z;
        double dist = Math.sqrt(Math.pow(c.x() - sx, 2) + Math.pow(c.y() - sy, 2) + Math.pow(c.z() - sz, 2));
        int flight = (int) Math.ceil(dist / speed) + FLIGHT_SLACK;
        int horizon = Math.min(MAX_HORIZON, lead + flight + HORIZON_SLACK);
        Level lv = t.level();
        List<Futures.Path> paths = roll(tr, t, horizon);
        Intercept.Result r = Intercept.solve(paths, sx, sy, sz, speed, shooterMotion.x, shooterMotion.y,
                shooterMotion.z, lead, (from, to) -> blocked(lv, from, to),
                heldAim(tr.lastAim, tr.lastAimAt, now));
        tr.solvedAt = now;
        tr.solvedSpeed = speed;
        tr.solvedDelay = launchDelay;
        tr.result = r;
        if (r != null) {
            tr.lastAim = new double[]{r.aimX(), r.aimY(), r.aimZ()};
            tr.lastAimAt = now;
        }
        tr.paths = paths;
        return r;
    }

    /** Where {@code tr} may go from its newest sample over the next {@code horizon} ticks. */
    private List<Futures.Path> roll(Tracked tr, LivingEntity t, int horizon) {
        if (floor == null) floor = PlaceRules.floor(t.level());
        Sample c = tr.motion.arrival(0);
        FlightModel.Floor ground = rollFloor(floor, c, bridgingBlock(t.getMainHandItem()));
        return Futures.roll(state(tr.motion.arrival(1), c), c.yaw(), tr.habits, ground, horizon, pace(t));
    }

    /**
     * How hard the keys push {@code t} on the ground, against an ordinary player: the server sends everyone's speed
     * attribute, and with it Speed, Slowness and Soul Speed. A mob's speed counts twice, as its keys and as its push.
     */
    private static double pace(LivingEntity t) {
        AttributeInstance speed = t.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return 1;
        double v = speed.getValue();
        if (!(t instanceof Player)) return Math.max(0.2, Math.min(3, v * v / BASE_SPEED));
        // the sprint is in the keys already
        if (speed.hasModifier(SPRINT_MODIFIER)) v /= 1.3;
        return Math.max(0.2, Math.min(3, v / BASE_SPEED));
    }

    /**
     * Where someone may be, for a throw other than an arrow.
     *
     * @param paths their feet per tick, from the newest position the server sent
     * @param lead  how far along the paths they are on the server when something thrown now leaves your hand
     */
    public record Forecast(List<Futures.Path> paths, int lead) {
    }

    /**
     * The futures of {@code t} for something used this tick that is in the air for up to {@code ticks} ticks. Null when
     * {@code t} has not been tracked long enough.
     */
    public Forecast forecast(LivingEntity t, int ticks) {
        Tracked tr = tracked.get(t.getId());
        if (tr == null || tr.track.entity() != t || tr.motion.size() < MIN_SAMPLES) return null;
        int lead = lead((int) Math.round(latency.rtt()), now - tr.motion.arrival(0).tick(),
                LaunchTiming.USE_LAUNCH_DELAY);
        return new Forecast(roll(tr, t, Math.min(MAX_HORIZON, lead + ticks)), lead);
    }

    /**
     * Whether {@code t}'s track started again after a teleport and has too few samples to solve: its client-side
     * glide to the new spot is not a velocity, so a fallback aim should not lead it.
     */
    public boolean settling(LivingEntity t) {
        Tracked tr = tracked.get(t.getId());
        return tr != null && tr.track.entity() == t && settling(tr.motion);
    }

    static boolean settling(MotionTrack m) {
        return m.restartedByTeleport() && m.size() < MIN_SAMPLES;
    }

    /** The previous aim to hold against, or null when none was solved within {@link #HOLD_TICKS} ticks. */
    static double[] heldAim(double[] last, int lastAt, int now) {
        return last != null && now - lastAt <= HOLD_TICKS ? last : null;
    }

    /** Ticks the target moves before the shot arrives, apart from the flight: round trip, sample age, launch delay. */
    static int lead(int rtt, int sampleAge, int launchDelay) {
        return rtt + sampleAge + launchDelay;
    }

    /** The futures of the last solve for {@code t}, for drawing; empty when there was none. */
    public List<Futures.Path> paths(LivingEntity t) {
        Tracked tr = tracked.get(t.getId());
        return tr == null || tr.track.entity() != t ? List.of() : tr.paths;
    }

    /** Our tab-list ping is the round trip's only source here: Aim Assist sends nothing to time answers by. */
    private void seedLatency() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener conn = mc.getConnection();
        if (mc.player == null || conn == null) return;
        PlayerInfo info = conn.getPlayerInfo(mc.player.getUUID());
        if (info != null) latency.seedPing(info.getLatency());
    }

    /**
     * Adds the ticks since the last sample, when a new server position came this tick or they have stood still, and
     * learns the keys they imply.
     */
    private void record(Tracked t, LivingEntity e) {
        boolean arrived = t.track.serverFeetTick() == now;
        if (!arrived && t.motion.size() > 0 && now - t.motion.get(0).tick() <= STILL_TICKS) return;
        Vec3 f = t.track.serverFeet();
        boolean sneaking = e.isShiftKeyDown() || e.getPose() == Pose.CROUCHING;
        learn(t.motion, t.habits, new Sample(now, f.x, f.y, f.z, e.onGround(), e.getYRot(), e.isSprinting(),
                sneaking, e.hurtTime));
    }

    /**
     * Records {@code s} as an arrival in {@code motion} and teaches {@code habits} the keys of the span it closes, once
     * for each tick added. The keys are read per arrival and not per filled tick: a key change inside a span would
     * read from the straight-line fill as a burst of fake keys. A jump is counted on the first tick only, so one jump
     * counts once. Returns how many ticks were fed to the habits, 0 when the span teaches nothing.
     */
    static int learn(MotionTrack motion, Habits habits, Sample s) {
        int added = motion.arrive(s);
        if (added <= 0 || motion.arrivals() < MIN_SAMPLES) return 0;
        Sample a = motion.arrival(2), b = motion.arrival(1), c = motion.arrival(0);
        // a hit's knockback carries the body for the whole hurt time (10 ticks): its arc and the drag after it read
        // as forward, jump and stop keys the target never pressed, so nothing is learned while any of the three hurts
        if (a.hurtTime() > 0 || b.hurtTime() > 0 || c.hurtTime() > 0) return 0;
        // a span whose carried move was a teleport or a push reads that move's missing drag as a key
        if (motion.arrivals() > MIN_SAMPLES && InputGuess.infer(motion.arrival(3), a, b).pushed()) return 0;
        Keys k = InputGuess.infer(a, b, c);
        // once per arrival: the per-tick counters cannot tell a hopper (a jump on each landing) from a one-off jump
        if (b.onGround()) habits.landed(k.jump());
        Keys later = new Keys(k.forward(), k.strafe(), false, k.sprint(), k.sneak(), k.pushed());
        for (int i = 0; i < added; i++) habits.add(i == 0 ? k : later, b.onGround());
        return added;
    }

    /**
     * The state after the newest arrival {@code c}, built from the span since the arrival before it, {@code prev},
     * as {@link InputGuess} reads spans: the filled ticks between them are a straight line taking {@code c}'s flags,
     * so they say nothing of their own. The velocity is the span's last move times the drag {@link FlightModel#step}
     * picks from the ground state before that move; the keys' push is left to the roll-out.
     * <ul>
     * <li>A one-tick span is that move, with {@code prev}'s ground state.</li>
     * <li>A longer span that starts in the air (a landing one too: a hopper stands for one tick, the landing one) had
     * every move begin in the air: its mean move times air drag.</li>
     * <li>One on the ground at both ends: its mean move times ground drag.</li>
     * <li>A take-off span (ground, then air) holds the take-off move, with the jump boost and the full ground push,
     * which the span's mean would carry into the air: the take-off leaves on its first tick, its move {@code m0}
     * loses ground drag {@code g}, and the air moves after it hold about level (air push and air drag balance at
     * walking and sprinting speeds), so the last move is {@code m0 g} of a span summing to {@code m0 (1 + (n-1) g)};
     * then air drag.</li>
     * </ul>
     * The air's rise is the last move of the arc through the span ({@code m_k = (m_(k-1) - 0.08) * 0.98}), not its
     * mean, which runs about 0.04 a tick high on a jump.
     */
    static FlightModel.State state(Sample prev, Sample c) {
        int n = Math.max(1, c.tick() - prev.tick());
        double dx = c.x() - prev.x(), dz = c.z() - prev.z();
        double share; // the last move's share of the span's whole move
        double h;
        if (n == 1 || !prev.onGround() || c.onGround()) {
            share = 1.0 / n;
            h = prev.onGround() ? FlightModel.GROUND_DRAG_H : FlightModel.AIR_DRAG_H;
        } else {
            share = FlightModel.GROUND_DRAG_H / (1 + (n - 1) * FlightModel.GROUND_DRAG_H);
            h = FlightModel.AIR_DRAG_H;
        }
        double vy = c.onGround() ? 0 : (lastRise((c.y() - prev.y()) / n, n) - FlightModel.GRAVITY)
                * FlightModel.AIR_DRAG_Y;
        return new FlightModel.State(c.x(), c.y(), c.z(), dx * share * h, vy, dz * share * h, c.onGround());
    }

    /**
     * The last of {@code n} airborne vertical moves whose mean is {@code mean}. Each move is {@code (m - g) * d} of
     * the one before, so {@code m_k - C = (m_0 - C) * d^k} around the fall speed {@code C = -g d / (1 - d)}; the
     * mean pins {@code m_0}, and the last move follows.
     */
    private static double lastRise(double mean, int n) {
        double d = FlightModel.AIR_DRAG_Y;
        double terminal = -FlightModel.GRAVITY * d / (1 - d);
        double sum = 0, pow = 1;
        for (int k = 0; k < n; k++) {
            sum += pow;
            pow *= d;
        }
        return terminal + (mean - terminal) * n * (pow / d) / sum;
    }

    /**
     * The floor the futures of a target last seen at {@code c} roll out on. A target standing on the ground with a
     * full block in its main hand is taken to be bridging: it places the next block under itself as it walks, so the
     * floor is extended at its feet height for the whole horizon (higher ground still counts); rolled out on today's
     * blocks, every path of a bridger walks off the end of the bridge and falls. Otherwise the floor is unchanged.
     */
    static FlightModel.Floor rollFloor(FlightModel.Floor floor, Sample c, boolean holdsBlock) {
        if (!holdsBlock || !c.onGround()) return floor;
        double level = c.y();
        return new FlightModel.Floor() {
            @Override
            public double below(double x, double y, double z) {
                double top = floor.below(x, y, z);
                return level <= y + 1e-3 ? Math.max(top, level) : top;
            }

            @Override
            public double[] slide(double x, double y, double z, double dx, double dz) {
                return floor.slide(x, y, z, dx, dz);
            }
        };
    }

    /** Whether {@code s} is a block a bridger builds with: one whose collision shape is a full cube. */
    private static boolean bridgingBlock(ItemStack s) {
        return s.getItem() instanceof BlockItem bi && bi.getBlock().defaultBlockState()
                .isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** Whether a block's collision shape lies on the straight line between the two points. */
    private static boolean blocked(Level lv, double[] from, double[] to) {
        ClipContext ctx = new ClipContext(new Vec3(from[0], from[1], from[2]), new Vec3(to[0], to[1], to[2]),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
        return lv.clip(ctx).getType() == HitResult.Type.BLOCK;
    }
}
