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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    /** One opponent's history and the last solve for it. */
    private static final class Tracked {
        final TargetTrack track;
        final MotionTrack motion = new MotionTrack();
        final Habits habits;
        int seen;
        int solvedAt = Integer.MIN_VALUE;
        double solvedSpeed;
        Intercept.Result result;
        List<Futures.Path> paths = List.of();

        Tracked(LivingEntity e, double trust) {
            track = new TargetTrack(e);
            habits = new Habits(trust);
        }
    }

    private final Map<Integer, Tracked> tracked = new HashMap<>();
    private final Latency latency = new Latency();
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
     * The shot at {@code t} from a shooter whose eye is at {@code eye}, launching at {@code speed} blocks a tick while
     * moving by {@code shooterMotion} a tick (y only when airborne, as the caller passes it). Cached for the client
     * tick and target, since the inputs only change per tick. Null when {@code t} has not been tracked long enough
     * (under 3 samples) or no candidate aim is reachable.
     */
    public Intercept.Result solve(LivingEntity t, Vec3 eye, double speed, Vec3 shooterMotion) {
        Tracked tr = tracked.get(t.getId());
        if (tr == null || tr.track.entity() != t || tr.motion.size() < MIN_SAMPLES) return null;
        if (tr.solvedAt == now && tr.solvedSpeed == speed) return tr.result;
        Sample c = tr.motion.get(0), b = tr.motion.get(1);
        // the newest sample may be a tick old while the next position is on its way: it is where the paths start, so
        // that tick is lead like the round trip
        int lead = (int) Math.round(latency.rtt()) + (now - c.tick());
        double sx = eye.x, sy = eye.y - SPAWN_DROP, sz = eye.z;
        double dist = Math.sqrt(Math.pow(c.x() - sx, 2) + Math.pow(c.y() - sy, 2) + Math.pow(c.z() - sz, 2));
        int flight = (int) Math.ceil(dist / speed) + FLIGHT_SLACK;
        int horizon = Math.min(MAX_HORIZON, lead + flight + HORIZON_SLACK);
        Level lv = t.level();
        if (floor == null) floor = PlaceRules.floor(lv);
        List<Futures.Path> paths = Futures.roll(state(b, c), c.yaw(), tr.habits, floor, horizon);
        Intercept.Result r = Intercept.solve(paths, sx, sy, sz, speed, shooterMotion.x, shooterMotion.y,
                shooterMotion.z, lead, (from, to) -> blocked(lv, from, to));
        tr.solvedAt = now;
        tr.solvedSpeed = speed;
        tr.result = r;
        tr.paths = paths;
        return r;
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
     * counts once. Returns how many ticks were fed to the habits.
     */
    static int learn(MotionTrack motion, Habits habits, Sample s) {
        int added = motion.arrive(s);
        // a knock spread over filled ticks would read as a push along it on every tick but the first
        if (added <= 0 || knockedBatch(motion, added) || motion.arrivals() < MIN_SAMPLES) return 0;
        Sample b = motion.arrival(1);
        Keys k = InputGuess.infer(motion.arrival(2), b, motion.arrival(0));
        Keys later = new Keys(k.forward(), k.strafe(), false, k.sprint(), k.sneak(), k.pushed());
        for (int i = 0; i < added; i++) habits.add(i == 0 ? k : later, b.onGround());
        return added;
    }

    /**
     * Whether the {@code added} newest samples of {@code m}, filled in by one {@link MotionTrack#arrive}, end in a
     * fresh hurt: hurt time at 9 or more and above the sample before them. Every filled tick carries the arriving
     * hurt time, so {@link InputGuess} sees it rising on the first only, and the knock must not be learned from any.
     */
    static boolean knockedBatch(MotionTrack m, int added) {
        if (added <= 0 || added >= m.size()) return false; // nothing before the batch: no keys are inferred from it
        int hurt = m.get(0).hurtTime();
        return hurt >= 9 && hurt > m.get(added).hurtTime();
    }

    /**
     * The state after the newest sample: the move b → c was its velocity before drag, and the drag is picked from the
     * ground state before that move, as {@link FlightModel#step} does; the keys' push is left to the roll-out.
     */
    static FlightModel.State state(Sample b, Sample c) {
        double h = b.onGround() ? FlightModel.GROUND_DRAG_H : FlightModel.AIR_DRAG_H;
        double vy = c.onGround() ? 0 : (c.y() - b.y() - FlightModel.GRAVITY) * FlightModel.AIR_DRAG_Y;
        return new FlightModel.State(c.x(), c.y(), c.z(), (c.x() - b.x()) * h, vy, (c.z() - b.z()) * h,
                c.onGround());
    }

    /** Whether a block's collision shape lies on the straight line between the two points. */
    private static boolean blocked(Level lv, double[] from, double[] to) {
        ClipContext ctx = new ClipContext(new Vec3(from[0], from[1], from[2]), new Vec3(to[0], to[1], to[2]),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
        return lv.clip(ctx).getType() == HitResult.Type.BLOCK;
    }
}
