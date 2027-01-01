package dev.erebus.client.module.combat.crystal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * One instance per module: the engine's state and the per-tick entry points (design §8.2). It reads the world and
 * changes only its own caches, {@link Latency}, {@link ServerClock}, {@link GhostTracker} and the {@link TargetTrack}s:
 * never input, the camera, the input lock or the world.
 */
public final class CrystalEngine {
    /** How far around the eye the tick's entity snapshot reaches. */
    private static final double SNAPSHOT_RADIUS = 10;
    /** How far away a friend can still be hurt by a crystal you place: your reach and the blast's. */
    private static final double FRIEND_RANGE = BlastMath.CRYSTAL_POWER * 2 + 8;

    /** Click → answer delays. */
    public final Latency latency = new Latency();
    /** TPS, silence and setbacks. */
    public final ServerClock clock = new ServerClock();
    /** Crystal optimizer's local removals. */
    public final GhostTracker ghosts = new GhostTracker();

    private final Minecraft mc = Minecraft.getInstance();
    private final ExposureCache cache = new ExposureCache();
    private final DamageCalc calc = new DamageCalc(cache);
    private final SpotSearch spots = new SpotSearch(this);
    private final Map<LivingEntity, TargetTrack> tracks = new IdentityHashMap<>();

    private int now;
    private ClientLevel level;
    private List<Entity> snapshot;
    private Protection self;
    private @Nullable List<Friend> friends;
    private FlightModel.Floor floor;
    private final Map<TargetTrack, Map<Integer, Body>> predictions = new IdentityHashMap<>();
    // extraBoxes per (target, click tick), for this tick and this phantom list: a search asks for the same few lists
    // hundreds of times
    private final Map<TargetTrack, Map<Integer, List<AABB>>> extraCache = new IdentityHashMap<>();
    // the target's own boxes alone (no ghosts), likewise; the crystal-box check asks for them too
    private final Map<TargetTrack, Map<Integer, List<AABB>>> bodyCache = new IdentityHashMap<>();
    private final ThornsMemory thornsMemory = new ThornsMemory();
    private List<AABB> phantomsCache;
    private int phantomsVersion;

    /** Enable / world change: forget everything. */
    public void reset() {
        latency.reset();
        clock.reset();
        ghosts.clear();
        tracks.clear();
        cache.newTick();
        predictions.clear();
        clearExtraCache();
        snapshot = null;
        self = null;
        friends = null;
        floor = null;
        level = null;
        thornsMemory.clear();
    }

    /** Start of a pre-tick: newTick on caches, seed the ping, drop tracks of entities that are gone, update the rest. */
    public void beginTick(int now) {
        this.now = now;
        cache.newTick();
        predictions.clear();
        clearExtraCache();
        snapshot = null;
        self = null;
        friends = null;
        floor = null;
        if (mc.level != level) {
            tracks.clear();
            level = mc.level;
        }
        LocalPlayer p = mc.player;
        ClientPacketListener conn = mc.getConnection();
        if (p != null && conn != null) {
            PlayerInfo info = conn.getPlayerInfo(p.getUUID());
            if (info != null) latency.seedPing(info.getLatency());
        }
        latency.tpsFactor(20.0 / clock.tps());
        thornsMemory.expire(now);
        tracks.values().removeIf(t -> t.entity().isRemoved() || t.entity().level() != level || !t.entity().isAlive());
        // every tracked target every tick: a fresh hurt shows as damageCooldownTime == 20 for one tick only
        for (TargetTrack t : tracks.values()) t.update(now, latency);
    }

    /** The tick passed to the last {@link #beginTick}. */
    public int now() {
        return now;
    }

    /** Get or create the track of an entity; it is updated at most once per tick. */
    public TargetTrack track(LivingEntity e) {
        TargetTrack t = tracks.computeIfAbsent(e, TargetTrack::new);
        t.update(now, latency);
        return t;
    }

    /** The existing track of an entity, or null (no creation). */
    public @Nullable TargetTrack existingTrack(LivingEntity e) {
        return tracks.get(e);
    }

    /** This tick's snapshot: every non-removed entity within 10 blocks of the eye, the local player included. */
    public List<Entity> entities() {
        if (snapshot == null) {
            LocalPlayer p = mc.player;
            if (p == null || mc.level == null) return snapshot = List.of();
            Vec3 eye = p.getEyePosition(1f);
            snapshot = new ArrayList<>(mc.level.getEntities((Entity) null, new AABB(eye, eye).inflate(SNAPSHOT_RADIUS), e -> !e.isRemoved()));
        }
        return snapshot;
    }

    /** The local player's protection this tick, with its own effects read exactly. */
    public Protection selfProtection() {
        if (self == null) self = Protection.of(mc.player, -1, false);
        return self;
    }

    /** Candidates, rating and view selection (design §3). */
    public SearchResult search(SearchContext ctx) {
        return spots.search(ctx);
    }

    /** {@code SpotSearch.rate(current, ctx, true)}: the keep rule. */
    public Rating rate(Spot current, SearchContext ctx) {
        return spots.rate(current, ctx, true);
    }

    /**
     * Design §2.5 for a crystal that may be broken from now on ({@code earliestClick = now}): break now unless waiting
     * for the hurt window to end (at most 12 ticks) does clearly more than this crystal now and the next one then. The
     * centre is the standing crystal's position when it is still there, otherwise the base's.
     */
    public BreakTiming breakTiming(Spot spot, SearchContext ctx) {
        TargetTrack t = spot.target();
        t.update(now, latency);
        Vec3 center = spot.standing() != null && !spot.standing().isRemoved() ? spot.standing().position() : center(spot.base());
        if (spot.breach()) {
            // this one is for their cover, which doesn't care about hurt time: the next one is for them
            Body b = predict(t, now);
            return new BreakTiming(now, calc.estimate(center, b.feet(), b.box(), spots.protectionFor(t, ctx.rules()),
                    SpotSearch.window(t, ctx.rules()), now, t.hpTotal(), null));
        }
        Protection p = spots.protectionFor(t, ctx.rules());
        Blast early = spots.early(t, p, center, now, ctx.rules(), null);
        return early != null ? new BreakTiming(now, early) : spots.breakTiming(t, p, center, now, ctx.rules(), null);
    }

    /** Self damage now from a blast at center (§2.6): +Infinity when it could push us into the void. */
    public float selfDamage(Vec3 center) {
        return selfDamage(center, Math.max(1, Math.ceil(latency.up())), null);
    }

    /**
     * Self damage from a blast at center that happens {@code eta} ticks from now: the max over our feet now and our feet
     * carried by our velocity for {@code min(eta, 4)} ticks. Always fresh (our own hurt window isn't relied on) and never
     * shielded. +Infinity when the blast's push could carry us over the void (totems don't save from the void).
     */
    float selfDamage(Vec3 center, double eta, @Nullable BlockPos extraSolid) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return 0;
        return bystanderDamage(p, selfProtection(), p.getDeltaMovement(), center, eta, extraSolid);
    }

    /** {@link #selfDamage} from the blast after the next one at center: the first may break your own cover too. */
    float openedSelfDamage(Vec3 center, @Nullable BlockPos extraSolid) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || selfProtection().immune()) return 0;
        return calc.estimate(center, p.position(), p.getBoundingBox(), selfProtection(), HurtWindow.NONE, now,
                p.getHealth() + p.getAbsorptionAmount(), extraSolid, true).damage();
    }

    /** {@link #selfDamage(Vec3, double, BlockPos)} for any player it isn't meant for, moving at {@code velocity}. */
    private float bystanderDamage(Player p, Protection prot, Vec3 velocity, Vec3 center, double eta,
                                  @Nullable BlockPos extraSolid) {
        if (prot.immune()) return 0;
        float hp = p.getHealth() + p.getAbsorptionAmount();
        Vec3 feet = p.position();
        AABB box = p.getBoundingBox();
        double dist = feet.distanceTo(center);
        if (dist > BlastMath.CRYSTAL_POWER * 2) return 0;
        Vec3 off = velocity.scale(Math.min(Math.max(0, eta), 4));
        // cheap way out: no rays when even full exposure can't hurt and can't push far
        float bound = calc.bound(center, feet, prot, hp);
        if (off.lengthSqr() < 0.0025 && bound < 1.0f && 1 - dist / 12 <= 0.3) return bound;

        float taken = calc.estimate(center, feet, box, prot, HurtWindow.NONE, now, hp, extraSolid).damage();
        if (off.lengthSqr() >= 0.0025) {
            Vec3 moved = feet.add(off);
            taken = Math.max(taken, calc.estimate(center, moved, box.move(off), prot, HurtWindow.NONE, now, hp, extraSolid).damage());
        }
        // void push: ServerExplosion.java:186-205 (our explosion knockback resistance ignored: conservative)
        double push = (1 - dist / 12) * cache.exposure(center, box, extraSolid);
        if (push > 0.3) {
            double dx = feet.x - center.x, dz = feet.z - center.z, len = Math.sqrt(dx * dx + dz * dz);
            if (len > 1e-6) {
                double px = feet.x + dx / len * push * 4, pz = feet.z + dz / len * push * 4;
                if (!PlaceRules.groundUnder(mc.level, px, feet.y, pz)) return Float.POSITIVE_INFINITY;
            }
        }
        return taken;
    }

    /**
     * What Protect loot and Protect friends say to a blast at {@code center} in {@code eta} ticks: LOOT when it reaches
     * someone's dropped items, FRIEND when it would do a friend or teammate more than Max friend damage or could kill
     * them, or NONE.
     */
    public Reject othersCheck(Vec3 center, double eta, @Nullable BlockPos extraSolid, Rules rules) {
        if (spoilsLoot(center, rules)) return Reject.LOOT;
        return hurtsFriend(center, eta, extraSolid, rules) ? Reject.FRIEND : Reject.NONE;
    }

    boolean spoilsLoot(Vec3 center, Rules rules) {
        return rules.keepLoot() > 0 && LootWatch.inReach(center, BlastMath.CRYSTAL_POWER, rules.keepLoot());
    }

    boolean hurtsFriend(Vec3 center, double eta, @Nullable BlockPos extraSolid, Rules rules) {
        if (rules.maxFriendDamage() < 0 || mc.level == null) return false;
        for (Friend f : friends()) {
            float taken = bystanderDamage(f.who(), f.protection(), f.step(), center, eta, extraSolid);
            float hp = f.who().getHealth() + f.who().getAbsorptionAmount();
            if (FriendBlast.tooMuch(taken, hp, rules.maxFriendDamage())) return true;
        }
        return false;
    }

    /** Friends and teammates in reach of any crystal you can place, read once a tick. */
    private List<Friend> friends() {
        if (friends == null) {
            friends = new ArrayList<>();
            for (Player p : FriendBlast.near(mc.player.position(), FRIEND_RANGE)) {
                friends.add(new Friend(p, Protection.of(p, -1, false), FriendBlast.step(p)));
            }
        }
        return friends;
    }

    /** One friend this tick: their armor, and how far they moved over the last one. */
    private record Friend(Player who, Protection protection, Vec3 step) {
    }

    /**
     * The player just took Thorns damage from {@code wearer} at client tick {@code tick}: remember that player as a
     * Thorns wearer for a while, so the allowance still applies when the server hides the armour's enchantments.
     */
    public void noteThorns(@Nullable Entity wearer, int tick) {
        if (wearer != null) thornsMemory.note(wearer.getUUID(), tick);
    }

    /**
     * Whether this target has Thorns: their armour shows it, or their Thorns recently damaged us. Only that target gets
     * the allowance, never anyone else in the same fight.
     */
    public boolean targetThorns(TargetTrack t, int now) {
        if (t.protection().thorns()) return true;
        return thornsMemory.active(t.entity().getUUID(), now);
    }

    /**
     * §2.6 refusal for this taken value under rules: VOID (infinite), COULD_KILL_YOU (Anti suicide and
     * {@code taken + margin ≥ health + absorption}; a totem in our hand doesn't relax it), SELF_DAMAGE
     * ({@code taken > Max self damage}), or NONE. A target with Thorns gets the small allowance of
     * {@link SelfDamage#check}.
     */
    public Reject selfCheck(float taken, Rules rules, boolean targetThorns) {
        LocalPlayer p = mc.player;
        float hp = p == null ? 0 : p.getHealth() + p.getAbsorptionAmount();
        return SelfDamage.check(taken, hp, rules, targetThorns);
    }

    /**
     * Whether a crystal placed by a click at {@code clickTick} fits on {@code base}: this tick's snapshot (with {@code t}
     * replaced by the boxes it may hold on the server at the click's arrival, {@link #extraBoxes}), and the phantom boxes
     * of abandoned ghosts. The target's body must also be out of the crystal's whole 2×2×2 box, not just the column:
     * a crystal is never placed into the opponent, even when only its wider hitbox would reach them.
     */
    public boolean crystalFitsNow(BlockPos base, @Nullable TargetTrack t, int clickTick) {
        if (mc.level == null) return false;
        if (!PlaceRules.crystalFits(mc.level, base, entities(), t == null ? null : t.entity(), null, extraBoxes(t, clickTick), false)) {
            return false;
        }
        return t == null || targetClears(base, t, clickTick);
    }

    /**
     * Whether the opponent's own body is out of the crystal's space when a click at {@code clickTick} arrives: every box
     * it may hold either side of the arrival counts ({@link #targetBoxes}), so a spot the search picks and the cycle's
     * click gate both judge the same bodies. The space is the block column the game checks, so the block beside their
     * feet can take the crystal, and the whole 2×2×2 box while our hit's knock is carrying them. How close a moving
     * body comes past that is the score's to weigh ({@link #crowded}), not a reason to turn the spot down.
     */
    public boolean targetClears(BlockPos base, TargetTrack t, int clickTick) {
        return PlaceRules.crystalSpaceClear(base, targetBoxes(t, clickTick),
                t.clearing(now) ? PlaceRules.MAX_BODY_MARGIN : 0);
    }

    /**
     * Whether a moving opponent's predicted body comes within {@link #bodyMargin} of the crystal's column at that
     * click: they may turn round and be in it when the click arrives, and the server refuses the crystal.
     */
    public boolean crowded(BlockPos base, TargetTrack t, int clickTick) {
        return !PlaceRules.crystalSpaceClear(base, targetBoxes(t, clickTick), bodyMargin(t));
    }

    /**
     * {@link PlaceRules#bodyMargin} for t's latest server velocity across the ground. A body our hit is carrying off
     * keeps the whole box whatever the velocity seen so far: the knock reaches the server before its first position
     * reaches us.
     */
    public double bodyMargin(TargetTrack t) {
        if (t.clearing(now)) return PlaceRules.MAX_BODY_MARGIN;
        Vec3 v = t.serverVelocity();
        return PlaceRules.bodyMargin(Math.hypot(v.x, v.z));
    }

    /** Whether obsidian clicked at {@code clickTick} goes into {@code cell}; with requireMargin every box is inflated by 0.25. */
    public boolean obsidianFitsNow(BlockPos cell, @Nullable TargetTrack t, int clickTick, boolean requireMargin) {
        return PlaceRules.obsidianUnobstructed(cell, entities(), t == null ? null : t.entity(), extraBoxes(t, clickTick),
                requireMargin ? 0.25 : 0);
    }

    /** {@link Predictor#atArrival} with this engine's latency and floor, memoised for the tick. */
    public Body predict(TargetTrack t, int clickTick) {
        return predict(t, clickTick, 0);
    }

    /** {@link #predict} with the victim's keys after our hit's knock held (1), let go (0) or turned back (−1). */
    Body predict(TargetTrack t, int clickTick, int keys) {
        t.update(now, latency);
        // keyed by tick and keys together: 4 bits are plenty for −1..1
        return predictions.computeIfAbsent(t, k -> new HashMap<>())
                .computeIfAbsent(clickTick * 4 + keys + 1, c -> Predictor.atArrival(t, clickTick, now, latency, floor(), keys));
    }

    /**
     * How many ticks either side of a click's arrival t's predicted body also counts as there, at most
     * {@link #MAX_LAG_TICKS}: one when t has a ping of a tick or more, and one for each whole tick of jitter in our own
     * round trip. The server sees the victim where their own last move put it, and a click timed for the first tick the
     * body is predicted out of a block is refused whenever the server is a tick behind the prediction. A victim's ping
     * comes from the tab list, smoothed and up to half a minute old, so their moves can reach the server a tick later
     * than reckoned (seen in testing at 120 ms: a knock-up the prediction followed to a hundredth of a block, clicked a
     * tick early, refused), and jitter of ours can land the click a tick early. Either can be off the other way too, and
     * then a body flying into the spot is there a tick sooner. None of it applies to a mob or a player on the same
     * machine, and each tick of it can delay a spot by a tick, so it is spent only where it does.
     */
    public int lagTicks(TargetTrack t) {
        int victim = t.victimRttTicks() >= 1 ? 1 : 0;
        return Math.min(MAX_LAG_TICKS, victim + (int) Math.floor(latency.dev() + 1e-9));
    }

    static final int MAX_LAG_TICKS = 3;

    /**
     * The boxes t's own body may hold on the server when a click at {@code clickTick} arrives: its predicted body from
     * {@link #lagTicks} ticks before the arrival to as many after, each with its keys after our hit's knock held, let go
     * or turned back (a strafing player strafes on through the flight, or spams the other way: about a tenth of a block a
     * move either way, {@link TargetTrack#inputX}). Memoised for the tick (the predictions are too); the list returned
     * is shared and must not be modified. Crystal Aura also passes it to the view solver, which prefers a click line
     * clear of every body the server may still have there; if no view is clear of all of them it falls back to judging
     * the body where it really is (or will be at the click), so these boxes are a preference, not a veto.
     */
    public List<AABB> targetBoxes(TargetTrack t, int clickTick) {
        t.update(now, latency);
        return bodyCache.computeIfAbsent(t, k -> new HashMap<>()).computeIfAbsent(clickTick, c -> {
            int lag = lagTicks(t);
            List<AABB> out = new ArrayList<>(3 * (2 * lag + 1));
            for (int k = c - lag; k <= c + lag; k++) {
                for (int keys = -1; keys <= 1; keys++) {
                    AABB b = predict(t, k, keys).box();
                    if (!out.contains(b)) out.add(b);
                }
            }
            return List.copyOf(out);
        });
    }

    /**
     * {@link #targetBoxes} plus the phantoms of abandoned ghosts: every box a placement's column must stay out of.
     * Memoised for the tick and dropped when the phantom list changes; the list is shared and must not be modified.
     */
    List<AABB> extraBoxes(@Nullable TargetTrack t, int clickTick) {
        if (phantomsCache == null || phantomsVersion != ghosts.version()) {
            clearExtraCache();
            phantomsVersion = ghosts.version();
            phantomsCache = ghosts.phantoms(now);
        }
        if (t == null) return phantomsCache;
        return extraCache.computeIfAbsent(t, k -> new HashMap<>()).computeIfAbsent(clickTick, c -> {
            List<AABB> body = targetBoxes(t, c);
            List<AABB> out = new ArrayList<>(body.size() + phantomsCache.size());
            out.addAll(body);
            out.addAll(phantomsCache);
            return List.copyOf(out);
        });
    }

    private void clearExtraCache() {
        extraCache.clear();
        bodyCache.clear();
        phantomsCache = null;
    }

    /** The blast centre of a crystal on this base: the crystal's feet, {@code (x+.5, y+1, z+.5)}. */
    public static Vec3 center(BlockPos base) {
        return new Vec3(base.getX() + 0.5, base.getY() + 1, base.getZ() + 0.5);
    }

    /** This tick's floor over the level. */
    FlightModel.Floor floor() {
        if (floor == null) floor = mc.level == null ? (x, y, z) -> Double.NEGATIVE_INFINITY : PlaceRules.floor(mc.level);
        return floor;
    }

    /** The exposure cache, for the ray count. */
    public ExposureCache exposureCache() {
        return cache;
    }

    DamageCalc calc() {
        return calc;
    }
}
