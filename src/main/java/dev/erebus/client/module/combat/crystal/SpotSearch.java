package dev.erebus.client.module.combat.crystal;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.TurnPace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Candidates, rating, the keep rule and view selection (design §3). One rule, {@link #rate}, both picks a spot and keeps
 * it. A search stays inside a hard budget: geometry and an upper bound with no rays for every cell, then exact rating in
 * bound order (at most 8, branch and bound, at most {@link ExposureCache#RAY_BUDGET} rays; 14 and
 * {@link ExposureCache#HIT_RAY_BUDGET} in the search on a weapon hit's knock-up), then at most 6 view solves.
 */
public final class SpotSearch {
    /** Most targets one search looks at. */
    static final int MAX_TARGETS = 3;
    /** Grid half-width around the predicted feet, and its depth below the feet's block. */
    static final int GRID_XZ = 3, GRID_DOWN = 3;
    /** Most candidates rated exactly per search; in the search on a weapon hit's knock-up (see {@link ExposureCache#HIT_RAY_BUDGET}). */
    static final int MAX_EXACT = 8, MAX_EXACT_HIT = 14;
    /** Most view solves per search: the best few, then more when no view of them can be found. */
    static final int MAX_SOLVES = 6;
    /** A fresh obsidian spot must beat the best existing base by this much (outside a hit's free block). */
    static final double OBSIDIAN_MARGIN = 1.0;
    /** The crosshair tolerance a turn is timed to, and MouseSim's easing for the turn model. */
    static final double TURN_TOLERANCE = 4, TURN_EASE = 30;
    /** Longest hurt-time hold (ticks). */
    static final int MAX_HOLD = 12;
    /**
     * Longest wait (ticks) for the opponent's own body to leave a cell, a crystal's column or its box. The block they
     * stand on, or the cell they stand in, is the best spot of a hit crystal: a full knock-up carries them out in 2 to
     * 4 ticks, but netherite's knockback resistance (0.4) leaves a plain hit only a 0.24 lift and push, and then it
     * takes about 7.
     * The hurt window holds the first break to about 10 ticks after the hit anyway, so a wait that long costs little;
     * the score charges every tick of it. A search's timing waits only for a lift: one standing in the cell is still
     * there ten ticks later, so without a lift the click is timed for the tick it would go out. The cycle that works a
     * spot also waits for the opponent's own walk, on its own horizon ({@link #clearHorizon}).
     */
    public static final int MAX_CLEAR_WAIT = 10;
    /**
     * Longest wait (ticks) for the opponent's own walking to take their body out of a cell or a crystal's column and
     * box: the ticks the server's copy of them can be ahead of or behind the prediction (the smear the extra boxes
     * cover), plus a step or two. A body standing on the base never clears within it, so the spot is let go of at once
     * and another one worked, instead of aiming at a base that cannot be clicked while a free one waits.
     */
    public static final int WALK_CLEAR_WAIT = 4;

    /** Debug only (null otherwise): told every candidate of a search and what became of it. */
    public static java.util.function.Consumer<String> trace;

    private final CrystalEngine engine;
    private final Minecraft mc = Minecraft.getInstance();

    public SpotSearch(CrystalEngine engine) {
        this.engine = engine;
    }

    /** One candidate spot before it is rated. */
    private static final class Cand {
        BlockPos base;
        Kind kind;
        TargetTrack t;
        EndCrystal standing;
        BlockPos click;
        Direction face;
        Crosshair.Aim view;
        boolean current;
        double turn;
        double boundScore;
        /** The entities that can touch this base's column or cell (the target left out); null = the full snapshot. */
        List<Entity> ents;
        /** Timing and validity, worked out once by the bound and reused by the exact rating (same tick, same world). */
        Timing tm;
        boolean needBlock;
        Reject valid;
    }

    /** Timing of one candidate's actions (client ticks). */
    private record Timing(int turnT, boolean needBlock, int obs, int place, int earliestBreak, boolean confident, int waited) {
    }

    /**
     * The best spot over {@code ctx.targets()} (at most 3), with a solved view, or null and the most telling reason.
     * {@code exactRated} counts the candidates rated with rays.
     */
    public SearchResult search(SearchContext ctx) {
        LocalPlayer p = mc.player;
        Level level = mc.level;
        if (p == null || level == null) return new SearchResult(null, Reject.NO_TARGET, 0);
        List<TargetTrack> targets = new ArrayList<>();
        for (TargetTrack t : ctx.targets()) {
            if (targets.size() >= MAX_TARGETS) break;
            if (t == null || t.entity().isRemoved() || !t.entity().isAlive()) continue;
            t.update(ctx.now(), engine.latency);
            targets.add(t);
        }
        if (targets.isEmpty()) return new SearchResult(null, Reject.NO_TARGET, 0);

        // 1. cells, with geometry and validity only
        List<Cand> cands = new ArrayList<>();
        Reject boundWhy = Reject.NO_BASE;
        Vec3 eye = p.getEyePosition(1f);
        List<EndCrystal> crystals = standingCrystals(ctx, eye, p.entityInteractionRange() - 0.1);
        for (TargetTrack t : targets) collect(ctx, t, level, p, eye, crystals, cands);

        // 2. upper bounds
        List<Cand> live = new ArrayList<>();
        for (Cand c : cands) {
            Reject r = bound(c, ctx);
            if (trace != null) trace.accept(c.base.toShortString() + " " + c.kind + " turn=" + Math.round(c.turn) + " bound="
                    + (r == Reject.NONE ? String.format(java.util.Locale.ROOT, "%.1f", c.boundScore) : r)
                    + (c.tm != null ? " obs+" + (c.tm.obs() - ctx.now()) + " place+" + (c.tm.place() - ctx.now()) : ""));
            if (r == Reject.NONE) live.add(c);
            else boundWhy = pickWhy(boundWhy, r);
        }
        live.sort(Comparator.comparingDouble((Cand c) -> c.boundScore).reversed());

        // 3. exact rating, in bound order
        List<Spot> ok = new ArrayList<>();
        Reject firstExact = null;
        int exact = 0;
        double best = Double.NEGATIVE_INFINITY;
        boolean onHit = false;
        for (TargetTrack t : targets) onHit |= t.hitTick() != TargetTrack.NEVER && t.liftLive(ctx.now());
        int maxExact = onHit ? MAX_EXACT_HIT : MAX_EXACT;
        int budget = onHit ? ExposureCache.HIT_RAY_BUDGET : ExposureCache.RAY_BUDGET;
        for (Cand c : live) {
            if (exact >= maxExact || best >= c.boundScore || engine.exposureCache().overBudget(budget)) break;
            Rating r = rateCand(c, ctx);
            // a friend rules out the best spots in a row: those don't use up the tries (their rays still count)
            if (r.reject() != Reject.FRIEND) exact++;
            if (trace != null) trace.accept("  exact " + c.base.toShortString() + " " + (r.ok()
                    ? String.format(java.util.Locale.ROOT, "score=%.1f dealt=%.1f", r.spot().score(), r.spot().dealt()) : r.reject()));
            if (r.ok()) {
                ok.add(r.spot());
                best = Math.max(best, r.spot().score());
            } else if (firstExact == null) firstExact = r.reject();
        }
        if (ok.isEmpty()) {
            Reject why = firstExact != null ? firstExact : boundWhy;
            return new SearchResult(null, why, exact);
        }
        ok.sort(Comparator.comparingDouble(Spot::score).reversed());

        // 4. views for the best ones
        if (ctx.views() == null) return new SearchResult(ok.getFirst(), Reject.NONE, exact);
        int solves = 0;
        for (Spot s : ok) {
            if (solves >= MAX_SOLVES) break;
            solves++;
            Crosshair.Aim v = ctx.views().solve(s.base(), s.clickBlock(), s.clickFace(), s.standing(), s.target(), s.clickTick());
            if (trace != null) trace.accept("  view " + s.base().toShortString() + " " + (v != null));
            if (v != null) return new SearchResult(s.withView(v), Reject.NONE, exact);
        }
        return new SearchResult(null, Reject.NO_VIEW, exact);
    }

    /** The more telling of two reasons for an empty search: damage beats blockage beats "no base". */
    private static Reject pickWhy(Reject a, Reject b) {
        return rank(b) > rank(a) ? b : a;
    }

    private static int rank(Reject r) {
        return switch (r) {
            case NO_BASE, NONE, NO_TARGET -> 0;
            case OUT_OF_REACH -> 1;
            case BLOCKED -> 2;
            case NO_VIEW -> 3;
            case TOO_WEAK -> 4;
            case SHIELDED -> 5;
            default -> 6;
        };
    }

    /**
     * The crystals any target could have broken this search: alive, ours unless Break = Any, and within entity reach.
     * Worked out once per search instead of once per target.
     */
    private List<EndCrystal> standingCrystals(SearchContext ctx, Vec3 eye, double entityReach) {
        List<EndCrystal> out = new ArrayList<>();
        for (Entity e : engine.entities()) {
            if (!(e instanceof EndCrystal crystal) || crystal.isRemoved() || !crystal.isAlive()) continue;
            if (!ctx.rules().breakAny() && (ctx.owned() == null || !ctx.owned().test(crystal))) continue;
            if (Math.sqrt(crystal.getBoundingBox().distanceToSqr(eye)) > entityReach) continue;
            out.add(crystal);
        }
        return out;
    }

    /** The grid cells and standing crystals for one target that pass geometry (no rays, about 3 block reads a cell). */
    private void collect(SearchContext ctx, TargetTrack t, Level level, LocalPlayer p, Vec3 eye, List<EndCrystal> crystals,
                         List<Cand> out) {
        Rules rules = ctx.rules();
        int now = ctx.now();
        Body b0 = engine.predict(t, now + 2 + (int) Math.ceil(engine.latency.answer()) + 1);
        double ground = b0.airborne() ? engine.floor().below(b0.feet().x, b0.feet().y, b0.feet().z) : b0.feet().y;
        if (Double.isInfinite(ground)) ground = p.getY();
        int originY = Mth.floor(ground + 1e-3);
        int cx = Mth.floor(b0.feet().x), cz = Mth.floor(b0.feet().z);
        boolean obsidian = ctx.haveObsidian() && ctx.haveCrystals() && ctx.obsidianAllowed() != null && ctx.obsidianAllowed().test(t);
        double blockReach = p.blockInteractionRange() + 0.3, entityReach = p.entityInteractionRange() - 0.1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // the snapshot cut down, once, to what can touch this grid's columns and cells, bucketed by column: a cell then
        // scans a handful of entities instead of everything within 10 blocks (hundreds of drops after a kill)
        Entity target = t.entity();
        ColumnIndex<Entity> index = new ColumnIndex<>(cx - GRID_XZ, cz - GRID_XZ, 2 * GRID_XZ + 1, originY - GRID_DOWN, originY,
                engine.entities(), Entity::getBoundingBox, e -> e != target && !e.isSpectator() && !e.isRemoved());

        if (ctx.haveCrystals()) {
            for (int y = originY - GRID_DOWN; y <= originY; y++) {
                if (!(eye.y > y + 1 + 0.03)) continue;
                for (int x = cx - GRID_XZ; x <= cx + GRID_XZ; x++) {
                    for (int z = cz - GRID_XZ; z <= cz + GRID_XZ; z++) {
                        m.set(x, y, z);
                        if (!reachable(m, eye, blockReach, entityReach)) continue;
                        if (!PlaceRules.loadedAndInside(level, m)) continue;
                        BlockState s = level.getBlockState(m);
                        Kind kind;
                        BlockPos click;
                        Direction face = null;
                        if (PlaceRules.isBase(s)) {
                            kind = Kind.BASE;
                            click = m.immutable();
                        } else if (obsidian) {
                            PlaceRules.BlockPlan plan = PlaceRules.obsidianPlan(level, m);
                            if (plan == PlaceRules.BlockPlan.NONE) continue;
                            kind = Kind.OBSIDIAN;
                            if (plan == PlaceRules.BlockPlan.ON_SUPPORT) {
                                click = m.below();
                                face = Direction.UP;
                            } else click = m.immutable();
                        } else continue;
                        if (!level.getBlockState(m.above()).isAir()) continue;
                        BlockPos base = m.immutable();
                        if (ctx.parked() != null && ctx.parked().test(base)) {
                            if (trace != null) trace.accept(base.toShortString() + " " + kind + " parked");
                            continue;
                        }
                        Cand c = new Cand();
                        c.base = base;
                        c.kind = kind;
                        c.t = t;
                        c.click = click;
                        c.face = face;
                        c.ents = index.at(x, y, z);
                        c.current = isCurrent(ctx, base, kind, t);
                        if (c.current) c.view = ctx.current().view();
                        c.turn = turnFor(c, p);
                        if (!c.current && c.turn > rules.maxTurn()) {
                            if (trace != null) {
                                trace.accept(base.toShortString() + " " + kind + " turn=" + Math.round(c.turn)
                                        + " too far");
                            }
                            continue;
                        }
                        out.add(c);
                    }
                }
            }
        }

        // crystals that already stand: break them where they are
        for (EndCrystal crystal : crystals) {
            if (crystal.position().distanceToSqr(b0.feet()) > 13 * 13) continue;
            BlockPos base = crystal.blockPosition().below();
            if (ctx.parked() != null && ctx.parked().test(base)) continue;
            Cand c = new Cand();
            c.base = base;
            c.kind = Kind.STANDING;
            c.t = t;
            c.standing = crystal;
            c.click = base;
            c.ents = index.at(base.getX(), base.getY(), base.getZ());
            c.current = isCurrent(ctx, base, Kind.STANDING, t);
            if (c.current) c.view = ctx.current().view();
            c.turn = turnFor(c, p);
            if (!c.current && c.turn > rules.maxTurn()) continue;
            out.add(c);
        }
    }

    private static boolean isCurrent(SearchContext ctx, BlockPos base, Kind kind, TargetTrack t) {
        Spot cur = ctx.current();
        return cur != null && cur.base().equals(base) && cur.kind() == kind && cur.target() == t;
    }

    /**
     * Cheap reach, no rays: the eye is above the top face (it must be visible, Grim PositionPlace, and the one view
     * needs it), the top centre is within block reach + 0.3, and the crystal box within entity reach − 0.1.
     */
    private static boolean reachable(BlockPos base, Vec3 eye, double blockReach, double entityReach) {
        if (!(eye.y > base.getY() + 1 + 0.03)) return false;
        double dx = base.getX() + 0.5 - eye.x, dy = base.getY() + 1 - eye.y, dz = base.getZ() + 0.5 - eye.z;
        if (dx * dx + dy * dy + dz * dz > blockReach * blockReach) return false;
        return PlaceRules.crystalBox(base).distanceToSqr(eye) <= entityReach * entityReach;
    }

    /** Degrees to turn: to the solved view when there is one, otherwise to the top centre (or the crystal). */
    private static double turnFor(Cand c, LocalPlayer p) {
        if (c.view != null) {
            return Math.hypot(Mth.wrapDegrees(c.view.yaw() - p.getYRot()), c.view.pitch() - p.getXRot());
        }
        if (c.standing != null && !c.standing.isRemoved()) {
            Vec3 at = c.standing.getBoundingBox().getCenter();
            return Crosshair.turnTo(at.x, at.y, at.z);
        }
        return Crosshair.turnTo(c.base.getX() + 0.5, c.base.getY() + 1, c.base.getZ() + 0.5);
    }

    private Timing timing(Cand c, SearchContext ctx, @Nullable EndCrystal standing, boolean needBlock) {
        Rules rules = ctx.rules();
        int now = ctx.now();
        double speed = TurnPace.sized(c.turn, rules.turnMinSpeed(), rules.turnMaxSpeed());
        int turnT = TurnModel.ticks(c.turn, TURN_TOLERANCE, speed, rules.turnMinSpeed(), TURN_EASE);
        int answer = (int) Math.ceil(engine.latency.answer());
        int react = Math.max(0, rules.reactLow());
        int ready = now + turnT;
        List<Entity> ents = ents(c);
        Entity target = c.t.entity();
        // a cell or crystal space the opponent's own body holds right now is worth waiting out only while a lift is
        // carrying them off (see TargetTrack.clearing). Standing there, they are there ten ticks later too, so the click
        // is timed for the tick it would go out and the search takes a spot that is free then, at once
        boolean lift = c.t.clearing(now);
        int obs = needBlock && lift ? firstClear(k -> PlaceRules.obsidianUnobstructed(c.base, ents, target, engine.extraBoxes(c.t, k), 0), ready) : ready;
        // obsidianFitsNow(base, t, obs, true), over the candidate's entities, with the opponent's exact body when they
        // are standing there (the lag/key smear only matters while a lift is carrying them off)
        boolean confident = needBlock
                && PlaceRules.obsidianUnobstructed(c.base, ents, target, engine.extraBoxes(lift ? c.t : null, obs), 0.25)
                && (lift || !engine.predict(c.t, obs).box().intersects(new AABB(c.base)));
        int placeAt = needBlock ? obs + (confident ? 1 : answer) : ready;
        // the crystal goes down on the first tick its whole 2×2×2 box clears the lifted opponent, not just the block
        // column the game checks: a body in either would be a crystal placed inside them
        int place = standing == null && lift ? firstClear(k -> PlaceRules.columnClear(c.base, ents, target, null, engine.extraBoxes(c.t, k))
                && engine.targetClears(c.base, c.t, k), placeAt) : placeAt;
        int earliestBreak = standing != null ? ready + react : place + answer + react;
        return new Timing(turnT, needBlock, obs, place, earliestBreak, confident, (obs - ready) + (place - placeAt));
    }

    /**
     * The first click tick from {@code from} on, at most {@link #MAX_CLEAR_WAIT} later, at which {@code clear} holds; {@code from}
     * itself when none does (the validity check then rejects the spot). Only the target's predicted body moves with the
     * tick, so a cell held by anything else stays blocked and costs at most these few predictions.
     */
    private static int firstClear(java.util.function.IntPredicate clear, int from) {
        for (int k = from; k <= from + MAX_CLEAR_WAIT; k++) {
            if (clear.test(k)) return k;
        }
        return from;
    }

    /**
     * Whether a click on one of the next {@code horizon} ticks fits: {@code fits} is asked for each tick after the
     * present one ({@code k = 1..horizon}). The present tick is not asked, the caller already knows it doesn't fit.
     */
    public static boolean clearsWithin(int horizon, java.util.function.IntPredicate fits) {
        for (int k = 1; k <= horizon; k++) {
            if (fits.test(k)) return true;
        }
        return false;
    }

    /**
     * The wait horizon (ticks) for a spot whose cell, crystal column or crystal box the opponent's own body fills. A
     * lift carries them out within {@link #MAX_CLEAR_WAIT}. Their own walk is waited for while it clears the space by the tick the
     * spot's next click is due ({@code turnTicks} away), plus the {@code lagTicks} the server's copy of them can be
     * behind the prediction by (the gate counts its boxes either side of a click), so a spot taken on a turn is held
     * through the turn and that smear rather than dropped before the click it was rated for — never less than
     * {@link #WALK_CLEAR_WAIT}, never more than {@link #MAX_CLEAR_WAIT} for a walk.
     */
    public static int clearHorizon(boolean lifting, int turnTicks, int lagTicks) {
        if (lifting) return MAX_CLEAR_WAIT + 2;
        return Math.max(WALK_CLEAR_WAIT, Math.min(MAX_CLEAR_WAIT, turnTicks + Math.max(0, lagTicks)));
    }

    /**
     * Upper bound score for a candidate with no rays, and its cheap rejects (validity, and damage that can't reach the
     * floor even at full exposure). Sets {@code c.boundScore}.
     */
    private Reject bound(Cand c, SearchContext ctx) {
        prepare(c, ctx);
        if (c.valid != Reject.NONE) return c.valid;
        EndCrystal standing = c.standing;
        boolean needBlock = c.needBlock;
        Timing tm = c.tm;
        Rules rules = ctx.rules();
        Protection p = protectionFor(c.t, rules);
        Vec3 center = centerOf(c);
        float hp = c.t.hpTotal();
        HurtWindow w = window(c.t, rules);
        Kind k = effectiveKind(needBlock, standing);
        boolean lift = c.t.liftLive(ctx.now());
        // the exact rating breaks at the earliest click (inside the hurt window: only the excess over the sword's f) or
        // holds for the window's end (fresh, but later and wherever the knock-up has carried them by then). Each is
        // bounded with its own damage and its own timing, so a spot isn't rated as if it had both.
        int early = tm.earliestBreak();
        Body atEarly = engine.predict(c.t, early);
        float b = engine.calc().bound(center, atEarly.feet(), p, hp, w, early);
        double score = boundScore(b, hp, p, early, lift, k, c, ctx);
        boolean aloft = atEarly.airborne();
        int free = w.freeClickTick();
        if (rules.waitOutHurt() && free > early && free - early <= MAX_HOLD) {
            Body atFree = engine.predict(c.t, free);
            float held = engine.calc().bound(center, atFree.feet(), p, hp, w, free);
            score = Math.max(score, boundScore(held, hp, p, free, lift, k, c, ctx));
            b = Math.max(b, held);
            aloft |= atFree.airborne();
        }
        float floor = damageFloor(c, ctx, aloft);
        boolean lethal = b > 0 && b >= hp;
        if (b < floor && !(rules.lethalOverride() && lethal)) return Reject.TOO_WEAK;
        c.boundScore = score;
        return Reject.NONE;
    }

    /** The score of a break clicked at {@code click} that does at most {@code b}, with no self damage: a bound on the exact score. */
    private double boundScore(float b, float hp, Protection p, int click, boolean lift, Kind k, Cand c, SearchContext ctx) {
        boolean lethal = b > 0 && b >= hp;
        double eta = click + engine.latency.up() - ctx.now();
        return Scoring.score(b, hp, lethal && !p.totem(), lethal && p.totem(), 0, eta, lift, k, c.turn) - obsidianMargin(k, c.t, ctx.now())
                - Scoring.lateCost(b, hp, late(c, ctx, click), lift)
                - Scoring.CLEAR_WAIT_WEIGHT * c.tm.waited() - crowdedCost(c);
    }

    /** Ticks between the first in which the opponent can be hurt in full again and a break clicked at {@code click}. */
    private static int late(Cand c, SearchContext ctx, int click) {
        return click - Math.max(ctx.now(), window(c.t, ctx.rules()).freeClickTick());
    }

    /** {@link Scoring#CROWDED_COST} for a crystal still to be placed right beside the opponent on the move. */
    private double crowdedCost(Cand c) {
        return c.standing == null && engine.crowded(c.base, c.t, c.tm.place()) ? Scoring.CROWDED_COST : 0;
    }

    /** Works out the candidate's timing and validity once; the bound and the exact rating both read them. */
    private void prepare(Cand c, SearchContext ctx) {
        if (c.tm != null) return;
        Level level = mc.level;
        c.needBlock = c.kind == Kind.OBSIDIAN && !PlaceRules.isBase(level.getBlockState(c.base));
        c.tm = timing(c, ctx, c.standing, c.needBlock);
        c.valid = validity(c, ctx, level, c.standing, c.needBlock, c.tm);
        // here rather than with the ratings: it costs no rays, and no spot near the loot should use one up
        if (c.valid == Reject.NONE && engine.spoilsLoot(centerOf(c), ctx.rules())) c.valid = Reject.LOOT;
    }

    /** Where this candidate's crystal stands, or will. */
    private static Vec3 centerOf(Cand c) {
        return c.standing != null ? c.standing.position() : CrystalEngine.center(c.base);
    }

    /** The entities a check of this candidate scans: its column's bucket, or the whole snapshot outside the grid. */
    private List<Entity> ents(Cand c) {
        return c.ents != null ? c.ents : engine.entities();
    }

    /** §3.2 for the candidate: BLOCKED when the server would refuse the obsidian or the crystal. */
    private Reject validity(Cand c, SearchContext ctx, Level level, @Nullable EndCrystal standing, boolean needBlock, Timing tm) {
        List<Entity> ents = ents(c);
        Entity target = c.t.entity();
        boolean lift = c.t.clearing(ctx.now());
        // A predicted opponent body on the click line is not a veto here: the view solver tries a clear point on the
        // face first and falls back to judging the body where it really is (or will be at the click), and the click gate
        // still uses the game's own crosshair. A center-point pre-reject dropped usable spots beside the opponent.
        if (needBlock) {
            if (!PlaceRules.obsidianUnobstructed(c.base, ents, target, engine.extraBoxes(lift ? c.t : null, tm.obs()), 0)) return Reject.BLOCKED;
            if (!lift && engine.predict(c.t, tm.obs()).box().intersects(new AABB(c.base))) return Reject.BLOCKED;
            if (!PlaceRules.crystalFits(level, c.base, ents, target, underway(ctx),
                    engine.extraBoxes(lift ? c.t : null, tm.place()), true)) return Reject.BLOCKED;
            // the crystal's own 2×2×2 box, wider than the column above it: standing on a neighbouring block is inside it
            if (!engine.targetClears(c.base, c.t, tm.place())) return Reject.BLOCKED;
            return Reject.NONE;
        }
        // a crystal on the base is the one to break first: rate the base as it will be once that crystal is gone
        int placeTick = standing != null ? tm.earliestBreak() + 1 : tm.place();
        // a standing crystal needs no free column: the opponent inside it is where we want them, so only the predicted
        // phantom boxes matter for the break. A fresh crystal does need the column clear when the click lands
        // (EndCrystalItem), so the opponent's body counts there at that click and not ten ticks on. Its own 2×2×2 box
        // is checked separately below, always over the boxes they may hold either side of the click.
        List<AABB> boxes = engine.extraBoxes(standing == null && lift ? c.t : null, placeTick);
        EndCrystal own = standing != null ? standing : underway(ctx);
        if (!PlaceRules.crystalFits(level, c.base, ents, target, own, boxes, false)) return Reject.BLOCKED;
        // a new crystal's own box must be free of the opponent too: beside the base is still inside the crystal
        if (standing == null && !engine.targetClears(c.base, c.t, placeTick)) return Reject.BLOCKED;
        return Reject.NONE;
    }

    /**
     * The crystal standing on the spot being worked. It is broken before anything goes down elsewhere, so it is not in
     * the way of a neighbouring base, although its box fills the columns of all eight.
     */
    private static @Nullable EndCrystal underway(SearchContext ctx) {
        return ctx.current() == null ? null : ctx.current().standing();
    }

    /** The spot's first click: the block, the crystal, or the break of the one standing there. */
    private static int firstClick(Timing tm, @Nullable EndCrystal standing) {
        return tm.needBlock() ? tm.obs() : standing != null ? tm.earliestBreak() : tm.place();
    }

    private static Kind effectiveKind(boolean needBlock, @Nullable EndCrystal standing) {
        return needBlock ? Kind.OBSIDIAN : standing != null ? Kind.STANDING : Kind.BASE;
    }

    /** The 2.0 a fresh block must beat existing bases by, except in the hit's free block where time already prices it. */
    private static double obsidianMargin(Kind k, TargetTrack t, int now) {
        if (k != Kind.OBSIDIAN) return 0;
        boolean freeBlock = t.hitTick() != TargetTrack.NEVER && t.liftLive(now);
        return freeBlock ? 0 : OBSIDIAN_MARGIN;
    }

    /**
     * Search floor Min damage; keeping the current spot: half of it in a lift, two-thirds otherwise. {@code aloft}: the
     * opponent is in the air at the blast, which is when Hole min damage may stand in for Min damage.
     */
    private static float damageFloor(Cand c, SearchContext ctx, boolean aloft) {
        float min = ctx.rules().minDamage();
        // In a 1x1 hole (or a surround on open ground) the walls cap what any crystal can do, about 2.5 through
        // Protection IV netherite. That is worth a crystal only while a hit has them up out of it: standing in the hole
        // a hit lifts no one far, every blast lands after the hit's hurt time once they are back down, and the low
        // floor had the aura spending a crystal (often an obsidian too) on every hit for a heart. Standing there, Min
        // damage rules as anywhere else.
        if (aloft && c.t.inHole()) min = Math.min(min, ctx.rules().holeMinDamage());
        if (!c.current) return min;
        return c.t.liftLive(ctx.now()) ? 0.5f * min : 0.67f * min;
    }

    /** The target's protection, rated as mortal when Target creative is on. */
    Protection protectionFor(TargetTrack t, Rules rules) {
        Protection p = t.protection();
        return rules.targetCreative() ? p.mortal() : p;
    }

    /**
     * The one rule for choosing and keeping: {@code current = true} skips the Max turn cull and uses the keep floor.
     * Re-reads the world: an obsidian spot whose block is there now is rated as a base, and a crystal standing on the
     * base (ours, mid-cycle) is rated as the one to break. Does not solve views; keeps the spot's view.
     */
    public Rating rate(Spot candidate, SearchContext ctx, boolean current) {
        LocalPlayer p = mc.player;
        Level level = mc.level;
        if (p == null || level == null || candidate == null) return new Rating(null, Reject.NO_TARGET);
        TargetTrack t = candidate.target();
        if (t == null || t.entity().isRemoved() || !t.entity().isAlive()) return new Rating(null, Reject.NO_TARGET);
        t.update(ctx.now(), engine.latency);
        Cand c = new Cand();
        c.base = candidate.base();
        c.kind = candidate.kind();
        c.t = t;
        c.click = candidate.clickBlock();
        c.face = candidate.clickFace();
        c.view = candidate.view();
        c.current = current;
        c.standing = candidate.standing() != null && !candidate.standing().isRemoved() ? candidate.standing() : crystalOn(c.base);
        Vec3 eye = p.getEyePosition(1f);
        if (c.standing != null) {
            if (Math.sqrt(c.standing.getBoundingBox().distanceToSqr(eye)) > p.entityInteractionRange() - 0.1) return new Rating(null, Reject.OUT_OF_REACH);
        } else if (!reachable(c.base, eye, p.blockInteractionRange() + 0.3, p.entityInteractionRange() - 0.1)) {
            return new Rating(null, Reject.OUT_OF_REACH);
        }
        if (!PlaceRules.loadedAndInside(level, c.base)) return new Rating(null, Reject.OUT_OF_REACH);
        c.turn = turnFor(c, p);
        if (!current && c.turn > ctx.rules().maxTurn()) return new Rating(null, Reject.NO_VIEW);
        if (c.kind == Kind.OBSIDIAN && !PlaceRules.isBase(level.getBlockState(c.base))
                && (PlaceRules.obsidianPlan(level, c.base) == PlaceRules.BlockPlan.NONE || !ctx.haveObsidian())) {
            return new Rating(null, Reject.BLOCKED);
        }
        return rateCand(c, ctx);
    }

    /** A crystal of this tick's snapshot standing on {@code base}, or null. */
    private @Nullable EndCrystal crystalOn(BlockPos base) {
        for (Entity e : engine.entities()) {
            if (e instanceof EndCrystal crystal && !crystal.isRemoved() && crystal.blockPosition().below().equals(base)) return crystal;
        }
        return null;
    }

    /** Exact rating (§3.4): validity, the break timing with rays, the hard rejects in order, and the score. */
    private Rating rateCand(Cand c, SearchContext ctx) {
        Level level = mc.level;
        Rules rules = ctx.rules();
        int now = ctx.now();
        EndCrystal standing = c.standing;
        prepare(c, ctx);
        if (c.valid != Reject.NONE) return new Rating(null, c.valid);
        boolean needBlock = c.needBlock;
        Timing tm = c.tm;

        Protection p = protectionFor(c.t, rules);
        Vec3 center = centerOf(c);
        BlockPos extraSolid = needBlock ? c.base : null;
        BreakTiming bt = breakTiming(c.t, p, center, tm.earliestBreak(), rules, extraSolid);
        Blast blast = bt.blast();
        Body tb = engine.predict(c.t, bt.clickTick());
        float floor = damageFloor(c, ctx, tb.airborne());
        if (trace != null) {
            trace.accept("    rate " + c.base.toShortString() + " click+" + (bt.clickTick() - now) + " early+" + (tm.earliestBreak() - now)
                    + String.format(java.util.Locale.ROOT, " dmg=%.1f f=%.1f fresh=%s feet=%.2f,%.2f,%.2f", blast.damage(), blast.f(), blast.fresh(),
                    tb.feet().x, tb.feet().y, tb.feet().z));
        }
        boolean weak = blast.damage() < floor && !(rules.lethalOverride() && blast.lethal());
        Spot through = breach(c, ctx, p, center, extraSolid, floor);
        if (weak && through != null) return new Rating(through, Reject.NONE);
        if (weak) {
            boolean shielded = blast.f() == 0 && p.shieldUp() && !p.immune() && blast.damage() == 0
                    && p.difficulty() != net.minecraft.world.Difficulty.PEACEFUL;
            return new Rating(null, shielded ? Reject.SHIELDED : Reject.TOO_WEAK);
        }
        double eta = bt.clickTick() + engine.latency.up() - now;
        float taken = engine.selfDamage(center, eta, extraSolid);
        Reject self = engine.selfCheck(taken, rules, engine.targetThorns(c.t, now));
        if (self != Reject.NONE) return new Rating(null, self);
        if (engine.hurtsFriend(center, eta, extraSolid, rules)) return new Rating(null, Reject.FRIEND);

        Kind k = effectiveKind(needBlock, standing);
        double score = Scoring.score(blast.damage(), c.t.hpTotal(), blast.kills(), blast.pops(), taken, eta, c.t.liftLive(now), k, c.turn)
                - Scoring.lateCost(blast.damage(), c.t.hpTotal(), late(c, ctx, bt.clickTick()), c.t.liftLive(now))
                - obsidianMargin(k, c.t, now) - Scoring.CLEAR_WAIT_WEIGHT * tm.waited() - crowdedCost(c);
        Spot s = new Spot(c.base, c.kind, c.t, standing, c.click, c.face, c.view, blast.damage(), taken, blast.lethal(),
                blast.pops(), blast.kills(), bt.clickTick(), firstClick(tm, standing), score, false);
        return new Rating(through != null && through.score() > score ? through : s, Reject.NONE);
    }

    /**
     * The spot as two blasts: one that breaks the blocks shielding the opponent, and the next crystal on the same base,
     * which then reaches them. Null when nothing shields them from here, when what does is too strong to break, or when
     * the second one wouldn't do {@code floor} either. Only for someone on the ground: in the air they are somewhere
     * else by the second blast.
     */
    private @Nullable Spot breach(Cand c, SearchContext ctx, Protection p, Vec3 center, @Nullable BlockPos extraSolid,
                                  float floor) {
        if (ctx.mayBreach() == null || !ctx.mayBreach().test(c.base) || c.t.clearing(ctx.now())) return null;
        int first = c.tm.earliestBreak(), now = ctx.now();
        Body b1 = engine.predict(c.t, first);
        if (b1.airborne()) return null;
        double seen = engine.exposureCache().exposure(center, b1.box(), extraSolid);
        if (seen > BREACH_BELOW) return null;
        double after = engine.exposureCache().openedExposure(center, b1.box(), extraSolid);
        if (after < seen + BREACH_GAIN) return null;
        Rules rules = ctx.rules();
        float hp = c.t.hpTotal();
        HurtWindow w = window(c.t, rules);
        Blast one = engine.calc().estimate(center, b1.feet(), b1.box(), p, w, first, hp, extraSolid);
        int second = first + (int) Math.ceil(engine.latency.answer()) + Math.max(0, rules.reactLow());
        // the weak first blast starts their hurt time, and the second then adds what it has over it
        HurtWindow w2 = one.fresh() && one.damage() > 0 && rules.waitOutHurt()
                ? new HurtWindow(first + 10, one.f()) : w;
        Body b2 = engine.predict(c.t, second);
        Blast two = engine.calc().estimate(center, b2.feet(), b2.box(), p, w2, second,
                Math.max(0.5f, hp - one.damage()), extraSolid, true);
        float dealt = one.damage() + two.damage();
        if (dealt < floor && !(rules.lethalOverride() && two.lethal())) return null;
        double eta = second + engine.latency.up() - now;
        float taken = Math.max(engine.selfDamage(center, first + engine.latency.up() - now, extraSolid),
                engine.openedSelfDamage(center, extraSolid));
        if (engine.selfCheck(taken, rules, engine.targetThorns(c.t, now)) != Reject.NONE) return null;
        if (engine.hurtsFriend(center, eta, extraSolid, rules)) return null;
        Kind k = effectiveKind(c.needBlock, c.standing);
        boolean lift = c.t.liftLive(now);
        double score = Scoring.score(dealt, hp, two.kills(), two.pops(), taken, eta, lift, k, c.turn)
                - Scoring.lateCost(dealt, hp, late(c, ctx, second), lift) - obsidianMargin(k, c.t, now)
                - Scoring.CLEAR_WAIT_WEIGHT * c.tm.waited() - crowdedCost(c) - Scoring.BREACH_COST;
        return new Spot(c.base, c.kind, c.t, c.standing, c.click, c.face, c.view, dealt, taken, two.lethal(),
                two.pops(), two.kills(), first, firstClick(c.tm, c.standing), score, true);
    }

    /** Cover worth breaking: at most this share of the opponent is in the open now, and this much more after. */
    static final double BREACH_BELOW = 0.7, BREACH_GAIN = 0.25;

    /**
     * The hurt window a spot is rated against. With Wait out hurt time off, none: every crystal is rated as if it
     * landed fresh. Rated with the window, a crystal inside it is worth only its excess over the last blast, close
     * to nothing, so the floor turned every one down until the window ended and the aura managed one crystal every
     * 11 ticks (2 a second) however low its timings were set. Off is the spam the setting promises: a crystal every
     * cycle, the one that lands as the window ends gets it all, and none waits on a guess of when that is.
     */
    static HurtWindow window(TargetTrack t, Rules rules) {
        return rules.waitOutHurt() ? t.hurtWindow() : HurtWindow.NONE;
    }

    /**
     * Design §2.5: the blast a spot is chosen for. That of a break clicked at {@code earliestClick}, or, when Wait out
     * hurt time is on and the click would land inside the opponent's hurt window (ending within 12 ticks) for less than
     * 0.8 of what a fresh hit would do and isn't lethal, the blast clicked at the window's end instead.
     */
    BreakTiming breakTiming(TargetTrack t, Protection p, Vec3 center, int earliestClick, Rules rules, @Nullable BlockPos extraSolid) {
        HurtWindow w = window(t, rules);
        Blast now = blastAt(t, p, center, w, earliestClick, extraSolid);
        if (!rules.waitOutHurt() || now.fresh() || w.freeClickTick() - earliestClick > MAX_HOLD) return new BreakTiming(earliestClick, now);
        Blast later = blastAt(t, p, center, w, w.freeClickTick(), extraSolid);
        if (now.lethal() || now.damage() >= 0.8f * later.damage()) return new BreakTiming(earliestClick, now);
        return new BreakTiming(w.freeClickTick(), later);
    }

    /**
     * The blast of breaking inside the opponent's hurt time at {@code click} and not holding for its end, when that is
     * worth it ({@link BreakTiming#early}); null when it is better held, or has nothing to be held for.
     */
    @Nullable Blast early(TargetTrack t, Protection p, Vec3 center, int click, Rules rules,
                          @Nullable BlockPos extraSolid) {
        HurtWindow w = window(t, rules);
        int free = w.freeClickTick();
        if (!rules.waitOutHurt() || w.freshAt(click) || free - click > MAX_HOLD) return null;
        Blast now = blastAt(t, p, center, w, click, extraSolid);
        if (now.damage() < BreakTiming.WORTH) return null;
        int answer = (int) Math.ceil(engine.latency.answer());
        int late = BreakTiming.late(click, free, answer, Math.max(0, rules.reactLow()));
        float held = blastAt(t, p, center, w, free, extraSolid).damage();
        float next = late == 0 ? held : blastAt(t, p, center, w, free + late, extraSolid).damage();
        float self = engine.selfDamage(center, click + engine.latency.up() - engine.now(), extraSolid);
        return BreakTiming.early(now.damage(), held, next, late, self) ? now : null;
    }

    private Blast blastAt(TargetTrack t, Protection p, Vec3 center, HurtWindow w, int click,
                          @Nullable BlockPos extraSolid) {
        Body b = engine.predict(t, click);
        return engine.calc().estimate(center, b.feet(), b.box(), p, w, click, t.hpTotal(), extraSolid);
    }
}
