package dev.erebus.client.module.combat.pearl;

import dev.erebus.client.module.combat.crystal.PlaceRules;
import dev.erebus.client.util.ExplosionDamage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where to throw an ender pearl to: every throw considered is flown with {@link PearlPhysics} through the real world
 * (block colliders, players, and the end crystals a pearl would set off), and the spot it would put you on is rated
 * against staying where you are.
 *
 * <p>A landing is rated on what a crystal fight wants from a position: the opponent inside your weapon reach (or
 * close to it) where they will be when you arrive, the low ground (about a block under them, see {@link PearlTactics}),
 * cover from their crystals (a hole, blast-proof blocks around your feet, and the worst crystal they could set off at
 * you there with real exposure), a crystal spot near them that you can reach from there and that hurts them more than
 * you, line of sight to them, and a short flight. It is thrown out when the
 * landing isn't safe: no floor within a few blocks (void, a long fall), lava, fire, cobwebs, powder snow, inside
 * blocks, a standing crystal that could kill you there, a throw that would hit a crystal on the way, or health that
 * wouldn't survive the pearl's own damage. Every candidate is also flown with the throw's worst-case spread, and a
 * throw whose spread lands somewhere unsafe is marked down or dropped, so edges and narrow ledges are only taken
 * when nothing else will do.
 *
 * <p>The search is a coarse sweep of yaw and pitch around the opponent, a finer pass around the best few landing
 * blocks, then the spread check on the finalists. It runs on a time budget and can be continued over several ticks.
 */
public final class PearlPlanner {
    /** What the landing should do for you. */
    public enum Goal {
        /** Weigh reach, low ground, cover and crystal spots together. */
        AUTO,
        /** Land inside weapon reach to hit at once. */
        ENGAGE,
        /** Land where their crystals can't reach you (a hole, the low ground beside them), near enough to fight from. */
        COVER
    }

    /**
     * The planner's inputs that come from the module's settings.
     *
     * @param minCrystal the least damage to them a crystal spot must do to count (Crystal Aura's Min damage: the
     *                   chained hit crystal is held to it)
     * @param maxSelf    the most damage to you a crystal spot may do (Crystal Aura's Max self damage)
     */
    public record Options(Goal goal, int maxTicks, float minHealthAfter, boolean avoidCrystals, boolean wantCrystal,
                          boolean haveObsidian, float minCrystal, float maxSelf) {
    }

    /**
     * A rated landing. {@code why} is non-null when it was refused, and then {@code score} is meaningless.
     *
     * @param reach    eyes to the opponent's predicted hitbox from there
     * @param height   your feet above theirs
     * @param cover    the blast-proof sides at your feet there, 0..4 (4: a hole)
     * @param danger   the worst crystal they could set off at you there on a base that stands now (full rating only)
     * @param base     the best crystal base reachable from there (null for none)
     * @param baseNet  that crystal's damage to them minus a share of yours
     */
    public record Landing(Vec3 feet, int ticks, double score, String why, double reach, double height, boolean visible,
                          BlockPos base, float baseNet, float selfDamage, int cover, float danger) {
        public boolean ok() {
            return why == null;
        }

        static Landing refused(Vec3 feet, int ticks, String why) {
            return new Landing(feet, ticks, Double.NEGATIVE_INFINITY, why, 0, 0, false, null, 0, 0, 0, 0);
        }
    }

    /** A throw: the view to throw from, and where it lands. */
    public record Plan(float yaw, float pitch, Landing landing, double[] path) {
    }

    /**
     * @param height scales {@link PearlTactics#heightValue}
     * @param cover  scales {@link PearlTactics#coverValue} and the cost of the worst crystal they could set off at you
     */
    private record Weights(double reach, double height, double crystal, double visible, double flight, double cover) {
    }

    private record Base(BlockPos pos, float damage, boolean planned) {
    }

    private static final Weights AUTO_W = new Weights(36, 10, 1.2, 20, 0.3, 1.0);
    private static final Weights ENGAGE_W = new Weights(46, 6, 1.2, 24, 0.35, 0.6);
    private static final Weights COVER_W = new Weights(22, 16, 1.0, 14, 0.25, 1.8);
    /** How far from their eyes the opponent can place a crystal (block reach, with a margin). */
    private static final double THEIR_REACH = 5.0;
    /** Blast resistance from which a block stops a crystal and survives it: obsidian, bedrock, anchors, ender chests. */
    private static final float BLAST_PROOF = 600;

    /** How far below the landing the floor may be before it is a fall we refuse. */
    private static final double MAX_DROP = 6;
    /** Below this the throw is a waste: you'd land about where you are. */
    private static final double MIN_TRAVEL = 2.0;
    /** Farther than this (horizontally) from the opponent, a landing is worth nothing in any goal. */
    private static final double USEFUL = 12;
    /**
     * Closer than this (horizontally) to the opponent is crowding them: their body hides the floor around them from
     * your crosshair (so the hit crystal has nowhere to go), every crystal near them is near you too, and your hit
     * knocks them out of reach. The best landings are a hit's distance away, not on top of them.
     */
    private static final double STANDOFF = 1.9;
    /** Ticks after the landing before your hit goes out (the teleport's round trip and a turn). */
    private static final int REACT_TICKS = 3;
    /** The worst-case spread checked on the finalists, as a fraction of the vanilla spread (covers ~93% of throws). */
    private static final double SPREAD_CHECK = 0.75;
    private static final int COARSE_KEEP = 8;
    private static final int FINAL_KEEP = 6;

    private static final Minecraft mc = Minecraft.getInstance();

    private final LivingEntity target;
    private final Options opt;
    private final Weights w;
    private final Level level;
    private final LocalPlayer player;
    // the thrower and the world as they are now: read again by refresh()
    private double eyeX, eyeY, eyeZ;
    private double knownX, knownY, knownZ;
    private boolean onGround;
    private float health;
    private float curYaw, curPitch;
    private double entityReach, blockReach;
    private ExplosionDamage.Reduction selfRed;
    private ExplosionDamage.Reduction targetRed;
    private final List<Entity> hittable = new ArrayList<>();
    private final List<EndCrystal> crystals = new ArrayList<>();
    private List<Entity> entities = List.of();
    /** Where the opponent was when the crystal bases were rated. */
    private Vec3 basesFor;
    private final Map<Integer, Vec3> predicted = new HashMap<>();
    private final List<Base> bases = new ArrayList<>();
    private final Stepper stepper = new Stepper();

    // the search
    private final List<float[]> coarse = new ArrayList<>();
    private int coarseNext;
    private final Map<BlockPos, Plan> bestPerBlock = new HashMap<>();
    private List<Plan> finalists;
    private Plan best;
    private String failure;
    private boolean done;
    private Landing stay;
    // the fine pass, continued across step() calls like the coarse sweep (its full ratings use exposure rays)
    private List<Plan> refineTop;
    private int refineAt;
    private int refineDy;
    private int refineDp;
    private List<Plan> refineAll;
    /**
     * The spread check's own place in {@link #refineAll}. It can't share {@link #refineAt}: a check cut short by the
     * budget left a small index there, and the next call's fine-pass loop (guarded by that same index) ran again from
     * it and pushed it past the fine pass's end, skipping the best-ranked throws of the spread check.
     */
    private int refineCheckAt;
    private int refineLast;
    private List<Plan> refineChecked;

    public PearlPlanner(LivingEntity target, Options opt) {
        this.target = target;
        this.opt = opt;
        this.w = switch (opt.goal()) {
            case ENGAGE -> ENGAGE_W;
            case COVER -> COVER_W;
            default -> AUTO_W;
        };
        this.player = mc.player;
        this.level = player.level();
        refresh();
        buildCoarse();
    }

    /**
     * Reads the thrower, the opponent and the entities around again: a plan made a few ticks ago is re-checked with
     * this right before the throw, from where you stand by then. The crystal bases are re-rated once the opponent has
     * moved more than a block from where they were rated.
     */
    public void refresh() {
        eyeX = player.getX();
        eyeY = player.getEyeY() - PearlPhysics.EYE_DROP;
        eyeZ = player.getZ();
        // the server adds the movement of our last move packet (getKnownMovement)
        knownX = player.getX() - player.xo;
        knownY = player.getY() - player.yo;
        knownZ = player.getZ() - player.zo;
        onGround = player.onGround();
        health = player.getHealth() + player.getAbsorptionAmount();
        curYaw = player.getYRot();
        curPitch = player.getXRot();
        entityReach = player.entityInteractionRange();
        blockReach = player.blockInteractionRange();
        selfRed = ExplosionDamage.reduction(player);
        targetRed = ExplosionDamage.reduction(target);
        predicted.clear();
        double reachOut = Math.max(64, player.distanceTo(target) + 32);
        entities = level.getEntities(player, player.getBoundingBox().inflate(reachOut));
        hittable.clear();
        crystals.clear();
        for (Entity e : entities) {
            if (e.isSpectator() || !e.isAlive()) continue;
            if (e instanceof EndCrystal c) crystals.add(c);
            if (e.canBeHitByProjectile() && !e.isPassengerOfSameVehicle(player)) hittable.add(e);
        }
        if (basesFor == null || basesFor.distanceToSqr(target.position()) > 1) {
            basesFor = target.position();
            findBases();
        }
        stay = rateStay();
    }

    // =====================================================================================================
    // Results
    // =====================================================================================================

    /** Whether the search has finished (see {@link #best()} and {@link #failure()}). */
    public boolean done() {
        return done;
    }

    /** The best throw found, or null. */
    public Plan best() {
        return best;
    }

    /**
     * The best throw the search has seen so far (quick rating), or null: the camera can start turning towards it while
     * the search goes on, since the final throw is usually close to it.
     */
    public Plan provisional() {
        if (best != null) return best;
        Plan top = null;
        for (Plan p : bestPerBlock.values()) {
            if (top == null || p.landing().score() > top.landing().score()) top = p;
        }
        return top;
    }

    /** The finalists, best first: fallbacks when the best one stops working while the camera turns. */
    public List<Plan> finalists() {
        return finalists == null ? List.of() : finalists;
    }

    /** Why there is no throw, when there isn't one. */
    public String failure() {
        return failure;
    }

    /** Staying where you are, rated the same way. */
    public Landing stay() {
        return stay;
    }

    public LivingEntity target() {
        return target;
    }

    // =====================================================================================================
    // The search
    // =====================================================================================================

    private void buildCoarse() {
        Vec3 tp = target.position().add(offset(10));
        double dx = tp.x - eyeX, dz = tp.z - eyeZ;
        double dist = Math.sqrt(dx * dx + dz * dz);
        float centerYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        // a near opponent can be reached around from wide angles; a far one only from a narrow cone
        double span = Math.clamp(Math.toDegrees(Math.atan2(6, Math.max(0.5, dist))) + 15, 25, 90);
        for (double yo = 0; yo <= span + 1e-6; yo += 4) {
            for (int s = (yo == 0 ? 1 : -1); s <= 1; s += 2) {
                float yaw = Mth.wrapDegrees(centerYaw + (float) (yo * s));
                for (float pitch = -88f; pitch <= 62f; pitch += 3f) coarse.add(new float[]{yaw, pitch});
            }
        }
    }

    /**
     * Continues the search for up to {@code budgetNanos}; true once it is finished. The coarse sweep and the fine
     * pass (with the spread checks) both span calls, each resuming where the last one ran out of time.
     */
    public boolean step(long budgetNanos) {
        if (done) return true;
        long end = System.nanoTime() + budgetNanos;
        while (coarseNext < coarse.size()) {
            float[] a = coarse.get(coarseNext++);
            consider(a[0], a[1]);
            if ((coarseNext & 31) == 0 && System.nanoTime() > end) return false;
        }
        if (!refine(end)) return false;
        done = true;
        return true;
    }

    private void consider(float yaw, float pitch) {
        Plan p = fly(yaw, pitch, 0, 0, false, false);
        if (p == null || !p.landing().ok()) return;
        BlockPos key = BlockPos.containing(p.landing().feet());
        Plan had = bestPerBlock.get(key);
        if (had == null || p.landing().score() > had.landing().score()) bestPerBlock.put(key, p);
    }

    /**
     * The fine pass around the best landing blocks, then the spread check on the finalists, continued across calls
     * like the coarse sweep: a full rating casts exposure rays, and doing all of them in the tick that ends the search
     * was the one place a plan could freeze a frame. True once it is finished.
     */
    private boolean refine(long end) {
        if (refineTop == null) {
            List<Plan> top = new ArrayList<>(bestPerBlock.values());
            if (top.isEmpty()) {
                failure = "no throw lands anywhere safe and useful";
                finalists = List.of();
                return true;
            }
            top.sort(Comparator.comparingDouble((Plan p) -> -p.landing().score()));
            if (top.size() > COARSE_KEEP) top = new ArrayList<>(top.subList(0, COARSE_KEEP));
            refineTop = top;
            refineAt = 0;
            refineDy = 0;
            refineDp = 0;
        }
        // the 5×5 window around each of the best throws, minus the centre itself
        while (refineAt < refineTop.size()) {
            if (refineDy >= 5) {
                refineDy = 0;
                refineAt++;
                continue;
            }
            Plan p = refineTop.get(refineAt);
            float dy = -2f + refineDy;
            float dp = -1.5f + refineDp * 0.75f;
            if (++refineDp >= 5) {
                refineDp = 0;
                refineDy++;
            }
            if (dy == 0 && dp == 0) continue;
            consider(Mth.wrapDegrees(p.yaw() + dy), Math.clamp(p.pitch() + dp, -90f, 90f));
            if (System.nanoTime() > end) return false;
        }
        if (refineAll == null) {
            List<Plan> all = new ArrayList<>(bestPerBlock.values());
            all.sort(Comparator.comparingDouble((Plan p) -> -p.landing().score()));
            refineAll = all;
            refineLast = Math.min(all.size(), FINAL_KEEP * 3);
            refineCheckAt = 0;
            refineChecked = new ArrayList<>();
        }
        while (refineCheckAt < refineLast && refineChecked.size() < FINAL_KEEP) {
            Plan from = refineAll.get(refineCheckAt++);
            Plan full = fly(from.yaw(), from.pitch(), 0, 0, true, false);
            if (full != null && full.landing().ok()) {
                Plan robust = spreadChecked(full, from.landing().score());
                if (robust != null) refineChecked.add(robust);
            }
            if (System.nanoTime() > end) return false;
        }
        List<Plan> checked = refineChecked;
        checked.sort(Comparator.comparingDouble((Plan p) -> -p.landing().score()));
        finalists = checked;
        if (checked.isEmpty()) {
            failure = "every landing is too risky with the pearl's spread";
            return true;
        }
        best = checked.get(0);
        return true;
    }

    /**
     * A fully rated throw flown again with its spread pushed to the corners: each corner that lands somewhere refused
     * costs a lot, and how far the corners scatter (and how much worse they rate) costs a little. Null if two or more
     * corners are refused. {@code quick} is the throw's own quick rating, which the corners' quick ratings are
     * compared with.
     */
    private Plan spreadChecked(Plan p, double quick) {
        int bad = 0;
        double scatter = 0;
        double[][] corners = {{SPREAD_CHECK, 0}, {-SPREAD_CHECK, 0}, {0, SPREAD_CHECK}, {0, -SPREAD_CHECK}};
        for (double[] c : corners) {
            Plan q = fly(p.yaw(), p.pitch(), c[0], c[1], false, false);
            if (q == null || !q.landing().ok()) {
                bad++;
                continue;
            }
            scatter = Math.max(scatter, q.landing().feet().distanceTo(p.landing().feet()));
            // a corner that is fine but much worse (out of reach, below them) also counts against the throw
            scatter += Math.max(0, quick - q.landing().score()) / 20;
        }
        if (bad >= 2) return null;
        Landing l = p.landing();
        double score = l.score() - bad * 30 - scatter * 3;
        Landing adj = new Landing(l.feet(), l.ticks(), score, null, l.reach(), l.height(), l.visible(), l.base(), l.baseNet(),
                l.selfDamage(), l.cover(), l.danger());
        Plan withPath = p.path() != null ? p : fly(p.yaw(), p.pitch(), 0, 0, false, true);
        return new Plan(p.yaw(), p.pitch(), adj, withPath != null ? withPath.path() : null);
    }

    /**
     * One throw from where you are now, flown and rated (null when it never lands within the tick limit or flies
     * off). {@code full} rates crystal spots and standing crystals with real explosion exposure; the quick rating
     * used for the sweep bounds them without rays.
     */
    private Plan fly(float yaw, float pitch, double spreadA, double spreadB, boolean full, boolean keepPath) {
        double[] v = PearlPhysics.launch(yaw, pitch, spreadA, spreadB, knownX, knownY, knownZ, onGround);
        stepper.reset();
        PearlPhysics.Flight f = PearlPhysics.fly(eyeX, eyeY, eyeZ, v, opt.maxTicks(), stepper, keepPath);
        if (!f.landed()) return null;
        Vec3 tele = new Vec3(f.landX(), f.landY(), f.landZ());
        Landing l;
        if (stepper.hitCrystal) l = Landing.refused(tele, f.ticks(), "the pearl would set off a crystal");
        else l = rate(tele, f.ticks(), yaw, pitch, full);
        return new Plan(yaw, pitch, l, f.path());
    }

    /**
     * A throw re-flown from where you stand now (you may have moved while the camera turned), with the exact view and
     * its spread checked: what the server will do with the throw if it goes out this tick. Null when it no longer
     * lands anywhere usable.
     */
    public Plan recheck(float yaw, float pitch) {
        refresh();
        Plan quick = fly(yaw, pitch, 0, 0, false, false);
        if (quick == null || !quick.landing().ok()) return quick;
        Plan p = fly(yaw, pitch, 0, 0, true, true);
        if (p == null || !p.landing().ok()) return p;
        return spreadChecked(p, quick.landing().score());
    }

    // =====================================================================================================
    // Rating a landing
    // =====================================================================================================

    private Landing rateStay() {
        Vec3 feet = player.position();
        return score(feet, 0, 0f, 0, curYaw, curPitch, true, true);
    }

    private Landing rate(Vec3 tele, int ticks, float yaw, float pitch, boolean full) {
        if (!level.hasChunkAt(BlockPos.containing(tele))) return Landing.refused(tele, ticks, "unloaded chunk");
        float w2 = player.getBbWidth() / 2, h = player.getBbHeight();
        AABB box = new AABB(tele.x - w2, tele.y, tele.z - w2, tele.x + w2, tele.y + h, tele.z + w2);
        if (!level.noCollision(box)) {
            // the teleport puts you there anyway: the client pushes you sideways out of a wall, and a head in a ceiling
            // falls out of it; nothing lifts you, so only those shifts count
            AABB free = null;
            outer:
            for (double dy : new double[]{0, -0.5, -1.0}) {
                for (double[] d : new double[][]{{0, 0}, {0.32, 0}, {-0.32, 0}, {0, 0.32}, {0, -0.32}, {0.32, 0.32}, {0.32, -0.32},
                        {-0.32, 0.32}, {-0.32, -0.32}}) {
                    AABB b = box.move(d[0], dy, d[1]);
                    if (level.noCollision(b)) {
                        free = b;
                        break outer;
                    }
                }
            }
            if (free == null) return Landing.refused(tele, ticks, "it would put you inside blocks");
            box = free;
        }
        double drop = Shapes.collide(Direction.Axis.Y, box, level.getBlockCollisions(null, box.expandTowards(0, -MAX_DROP, 0)), -MAX_DROP);
        if (drop <= -MAX_DROP + 1e-4) return Landing.refused(tele, ticks, "no floor under the landing");
        Vec3 feet = new Vec3((box.minX + box.maxX) / 2, box.minY + drop, (box.minZ + box.maxZ) / 2);
        if (feet.y < level.getMinY() + 1) return Landing.refused(tele, ticks, "the void");
        if (feet.distanceTo(player.position()) < MIN_TRAVEL) return Landing.refused(feet, ticks, "it would land where you are");
        String hazard = hazard(feet, w2, h);
        if (hazard != null) return Landing.refused(feet, ticks, hazard);
        float fall = (float) Math.max(0, Math.ceil(-drop - 3)); // the teleport resets your fall; this is the drop after it
        float taken = PearlPhysics.LANDING_DAMAGE + fall;
        return score(feet, ticks, taken, -drop, yaw, pitch, false, full);
    }

    /**
     * The rating proper, for a landing and for staying put ({@code stay}: no flight, no damage). Quick ({@code !full})
     * bounds explosion damage by distance alone: crystal spots by what they do to the opponent, standing crystals as
     * a penalty only (a wall may well cover you), so nothing is refused for a crystal until the full rating.
     */
    private Landing score(Vec3 feet, int ticks, float taken, double drop, float yaw, float pitch, boolean stay, boolean full) {
        float after = health - taken;
        if (!stay && after < opt.minHealthAfter()) return Landing.refused(feet, ticks, "too low on health for the pearl's damage");
        Vec3 off = feet.subtract(player.position());
        // a standing crystal next to where you land: the opponent only has to hit it
        float threat = 0;
        for (EndCrystal c : crystals) {
            if (c.position().distanceToSqr(feet) > 13 * 13) continue;
            float d = full ? ExplosionDamage.damage(player, off, c.position(), ExplosionDamage.CRYSTAL_POWER, null, null, selfRed)
                    : 0.5f * ExplosionDamage.maxDamage(player, off, c.position(), ExplosionDamage.CRYSTAL_POWER, selfRed);
            threat = Math.max(threat, d);
        }
        if (full && !stay && opt.avoidCrystals() && threat >= after - 1) {
            return Landing.refused(feet, ticks, "a standing crystal could kill you there");
        }

        Vec3 eye = feet.add(0, player.getEyeHeight(), 0);
        Vec3 tOff = offset(ticks + REACT_TICKS);
        AABB tPred = target.getBoundingBox().move(tOff);
        AABB tNow = target.getBoundingBox();
        double dPred = Math.sqrt(tPred.distanceToSqr(eye)), dNow = Math.sqrt(tNow.distanceToSqr(eye));
        double reach = 0.65 * dPred + 0.35 * dNow;
        double height = feet.y - (target.getY() + tOff.y);
        boolean visible = visible(eye, tPred);

        double s = 0;
        // reach: inside it with a margin scores fully, then it falls away over the next 2.5 blocks and turns negative
        double inner = entityReach - 0.3;
        s += reach <= inner ? w.reach() : w.reach() * Math.max(-0.6, 1 - (reach - inner) / 2.5);
        double hx = feet.x - (target.getX() + tOff.x), hz = feet.z - (target.getZ() + tOff.z);
        double apart = Math.sqrt(hx * hx + hz * hz);
        if (apart < STANDOFF && Math.abs(height) < 2) s -= 16 * (STANDOFF - apart) / STANDOFF; // crowding them (see STANDOFF)
        // the low ground and cover: a block under them, walled in, is where their crystals can't get at you
        int cover = coverSides(feet);
        s += w.height() * PearlTactics.heightValue(height, cover);
        s += w.cover() * PearlTactics.coverValue(cover);
        float danger = 0;
        if (full) {
            danger = danger(feet, off, target.getEyePosition().add(tOff));
            s -= w.cover() * 0.8 * Math.min(danger, 20);
            if (danger >= after - 1) s -= w.cover() * 10; // one crystal of theirs and you're dead there
        }
        if (visible) s += w.visible();
        // a crystal spot near them, reachable from here, that hurts them more than you
        BlockPos bestBase = null;
        float bestNet = 0, bestSelf = 0;
        if (opt.wantCrystal()) {
            for (Base b : bases) {
                if (b.damage() < opt.minCrystal()) continue; // the aura wouldn't take it
                Vec3 top = new Vec3(b.pos().getX() + 0.5, b.pos().getY() + 1, b.pos().getZ() + 0.5);
                if (top.distanceTo(eye) > blockReach - 0.25) continue;
                AABB me = new AABB(feet.x - 0.3, feet.y, feet.z - 0.3, feet.x + 0.3, feet.y + 1.8, feet.z + 0.3);
                if (me.intersects(PlaceRules.crystalColumn(b.pos())) || (b.planned() && me.intersects(new AABB(b.pos())))) continue;
                if (b.damage() <= bestNet) continue; // its net can't beat what we have (bases come strongest first)
                if (!full) { // quick: the strongest reachable base, your own damage left to the full rating
                    bestNet = b.damage();
                    bestBase = b.pos();
                    break;
                }
                float self = ExplosionDamage.damage(player, off, top, ExplosionDamage.CRYSTAL_POWER, b.planned() ? b.pos() : null, null, selfRed);
                if (self >= after - 2 || self > opt.maxSelf()) continue; // one you couldn't survive, or the aura would refuse
                // the aura has to put its crosshair on it from here: not through a block, and not through them
                if (!aimable(eye, b.pos(), tPred)) continue;
                // a spot beyond them is worth a little more: your hit knocks them into it, not away from it
                double far = PearlTactics.farSide(-hx, -hz, top.x - (target.getX() + tOff.x), top.z - (target.getZ() + tOff.z));
                float net = (float) (b.damage() - 0.6f * self + 1.5 * (far - 0.5));
                if (net > bestNet) {
                    bestNet = net;
                    bestBase = b.pos();
                    bestSelf = self;
                }
            }
            // the quick rating's net leaves out your own damage: scaled down so the two stay comparable
            s += bestBase != null ? w.crystal() * Math.min(full ? bestNet : bestNet * 0.75f, 20) : -12;
        }
        // safety and time
        s -= 2.5 * taken + 3 * threat;
        if (!level.getFluidState(BlockPos.containing(feet.x, feet.y + 0.2, feet.z)).isEmpty()) s -= 8; // no crits, slow
        s -= w.flight() * ticks;
        s -= 0.03 * Math.hypot(Mth.wrapDegrees(yaw - curYaw), pitch - curPitch);
        if (!stay && drop > 1.5) s -= 2 * drop; // a drop after the landing is time you aren't fighting
        return new Landing(feet, ticks, s, null, reach, height, visible, bestBase, bestNet, bestSelf, cover, danger);
    }

    /**
     * Whether a crosshair at {@code eye} can be put on the base at {@code pos}: some point of its top (or, for a
     * block still to be placed, of the cell) is reachable by a ray that no block collider stops and that doesn't pass
     * through the opponent's box, which the game's crosshair would pick instead.
     */
    private boolean aimable(Vec3 eye, BlockPos pos, AABB them) {
        AABB body = them.inflate(0.05);
        double y = pos.getY() + 1.0;
        double[][] pts = {{0.5, 0.5}, {0.2, 0.2}, {0.8, 0.2}, {0.2, 0.8}, {0.8, 0.8}};
        for (double[] q : pts) {
            Vec3 at = new Vec3(pos.getX() + q[0], y, pos.getZ() + q[1]);
            Vec3 d = at.subtract(eye);
            double t = PearlPhysics.segmentBox(eye.x, eye.y, eye.z, d.x, d.y, d.z, body.minX, body.minY, body.minZ, body.maxX, body.maxY,
                    body.maxZ);
            if (t >= 0 && t < 0.98) continue; // their body is in the way
            // stop just short of the face: the clip would otherwise report the base itself
            Vec3 end = eye.add(d.scale(0.98));
            if (level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()))
                    .getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    private static boolean blastProof(BlockState s) {
        return !s.isAir() && s.getBlock().getExplosionResistance() >= BLAST_PROOF;
    }

    /** The blast-proof blocks on the four sides of the block your feet are in, 0..4. */
    private int coverSides(Vec3 feet) {
        BlockPos at = BlockPos.containing(feet.x, feet.y + 0.01, feet.z);
        int n = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (blastProof(level.getBlockState(at.relative(d)))) n++;
        }
        return n;
    }

    /**
     * The worst single crystal the opponent could set off at you at {@code feet}, on obsidian or bedrock that stands
     * now within their reach: with real exposure, so the blocks you stand among count. Bases they would have to
     * place first are left out; a hole's own rim is obsidian and is counted.
     */
    private float danger(Vec3 feet, Vec3 off, Vec3 theirEye) {
        AABB me = new AABB(feet.x - 0.3, feet.y, feet.z - 0.3, feet.x + 0.3, feet.y + 1.8, feet.z + 0.3);
        BlockPos c = BlockPos.containing(feet.x, feet.y + 0.01, feet.z);
        float worst = 0;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -2, -3), c.offset(3, 1, 3))) {
            if (!PlaceRules.isBase(level.getBlockState(p)) || !level.getBlockState(p.above()).isAir()) continue;
            Vec3 top = new Vec3(p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5);
            if (top.distanceToSqr(theirEye) > THEIR_REACH * THEIR_REACH) continue;
            if (PlaceRules.crystalColumn(p).intersects(me)) continue; // you'd be standing in it
            if (ExplosionDamage.maxDamage(player, off, top, ExplosionDamage.CRYSTAL_POWER, selfRed) <= worst) continue;
            worst = Math.max(worst, ExplosionDamage.damage(player, off, top, ExplosionDamage.CRYSTAL_POWER, null, null, selfRed));
        }
        return worst;
    }

    /** Something at the landing you wouldn't want to stand in or on, or null. */
    private String hazard(Vec3 feet, float w2, float h) {
        AABB box = new AABB(feet.x - w2, feet.y, feet.z - w2, feet.x + w2, feet.y + h, feet.z + w2).inflate(0.05);
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 0.5, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            BlockState s = level.getBlockState(p);
            if (s.getFluidState().is(FluidTags.LAVA)) return "lava";
            if (s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || (s.getBlock() instanceof CampfireBlock && CampfireBlock.isLitCampfire(s))) return "fire";
            if (s.is(Blocks.COBWEB)) return "a cobweb";
            if (s.is(Blocks.POWDER_SNOW)) return "powder snow";
            if (s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE)) return "a block that hurts";
            if (p.getY() < feet.y - 0.01 && s.is(Blocks.MAGMA_BLOCK)) return "magma";
        }
        return null;
    }

    /** Whether any of their head, middle or feet can be seen from {@code eye}. */
    private boolean visible(Vec3 eye, AABB box) {
        double cx = (box.minX + box.maxX) / 2, cz = (box.minZ + box.maxZ) / 2;
        for (double f : new double[]{0.9, 0.5, 0.15}) {
            Vec3 p = new Vec3(cx, box.minY + (box.maxY - box.minY) * f, cz);
            if (level.clip(new ClipContext(eye, p, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()))
                    .getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    // =====================================================================================================
    // The opponent
    // =====================================================================================================

    /**
     * Where the opponent will be {@code ticks} from now, as an offset from where they are: their walk carried on for
     * a few ticks at most (people change direction), kept on a floor and out of walls.
     */
    private Vec3 offset(int ticks) {
        return predicted.computeIfAbsent(ticks, k -> {
            double vx = target.getX() - target.xo, vz = target.getZ() - target.zo;
            double h = Math.sqrt(vx * vx + vz * vz);
            if (h > 0.35) {
                vx *= 0.35 / h;
                vz *= 0.35 / h;
            }
            int n = Math.min(k, 8);
            Vec3 o = new Vec3(vx * n * 0.8, 0, vz * n * 0.8);
            AABB b = target.getBoundingBox().move(o);
            if (!level.noBlockCollision(target, b)) return Vec3.ZERO; // walking into a wall: they stop
            double drop = Shapes.collide(Direction.Axis.Y, b, level.getBlockCollisions(null, b.expandTowards(0, -3, 0)), -3);
            return drop <= -3 + 1e-4 ? o : o.add(0, drop, 0);
        });
    }

    /**
     * Crystal bases near where the opponent will be: standing obsidian and bedrock a crystal fits on, and (with
     * obsidian in the hotbar) cells a block could go into. Rated once for the opponent; per landing only reach and
     * your own damage differ.
     */
    private void findBases() {
        if (!opt.wantCrystal()) return;
        Vec3 off = offset(12);
        BlockPos c = BlockPos.containing(target.position().add(off));
        List<Base> found = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -2, -3), c.offset(3, 1, 3))) {
            BlockPos pos = p.immutable();
            BlockState s = level.getBlockState(pos);
            boolean planned;
            if (PlaceRules.isBase(s)) {
                if (!PlaceRules.crystalFits(level, pos, entities, player, List.of())) continue;
                planned = false;
            } else if (opt.haveObsidian()) {
                if (PlaceRules.obsidianPlan(level, pos) == PlaceRules.BlockPlan.NONE) continue;
                if (!level.getBlockState(pos.above()).isAir()) continue;
                if (!PlaceRules.obsidianUnobstructed(pos, entities, List.of(), 0)) continue;
                planned = true;
            } else {
                continue;
            }
            Vec3 top = new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
            if (ExplosionDamage.maxDamage(target, off, top, ExplosionDamage.CRYSTAL_POWER, targetRed) < 4) continue;
            float d = ExplosionDamage.damageIfMortal(target, off, top, ExplosionDamage.CRYSTAL_POWER, planned ? pos : null, null, targetRed);
            if (d >= 4) found.add(new Base(pos, d, planned));
        }
        found.sort(Comparator.comparingDouble((Base b) -> -b.damage()));
        bases.clear();
        bases.addAll(found.size() > 10 ? found.subList(0, 10) : found);
    }

    // =====================================================================================================
    // The world, as the pearl sees it
    // =====================================================================================================

    /** Block colliders through the game's own ray, then every entity a pearl can hit, with the tick's margin. */
    private final class Stepper implements PearlPhysics.World {
        boolean hitCrystal;

        void reset() {
            hitCrystal = false;
        }

        @Override
        public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
            double dx = tx - fx, dy = ty - fy, dz = tz - fz;
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-9) return -1;
            Vec3 from = new Vec3(fx, fy, fz), to = new Vec3(tx, ty, tz);
            BlockHitResult b = level.clipIncludingBorder(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    CollisionContext.empty()));
            double best = b.getType() == HitResult.Type.MISS ? 2 : b.getLocation().distanceTo(from) / len;
            Entity first = null;
            double margin = PearlPhysics.entityMargin(tick);
            AABB sweep = new AABB(fx, fy, fz, tx, ty, tz).inflate(1.0);
            for (Entity e : hittable) {
                AABB box = e.getBoundingBox();
                if (!box.intersects(sweep)) continue;
                AABB in = box.inflate(margin);
                double t = PearlPhysics.segmentBox(fx, fy, fz, dx, dy, dz, in.minX, in.minY, in.minZ, in.maxX, in.maxY, in.maxZ);
                if (t >= 0 && t < best) {
                    best = t;
                    first = e;
                }
            }
            if (best > 1) return -1;
            if (first instanceof EndCrystal) hitCrystal = true; // a pearl's hit sets a crystal off
            return best;
        }

        @Override
        public boolean water(double x, double y, double z) {
            return level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);
        }

        /** Far from the opponent and still going away from them, or well below them and falling: no use to anyone. */
        @Override
        public boolean pointless(double x, double y, double z, double vx, double vy, double vz) {
            double dx = x - target.getX(), dz = z - target.getZ();
            if (dx * dx + dz * dz > USEFUL * USEFUL && dx * vx + dz * vz > 0) return true;
            return y < target.getY() - 12 && vy < 0;
        }
    }

    /** Whether this player is someone a pearl plan is for (alive, not spectating). */
    public static boolean plannable(LivingEntity e) {
        return e != null && e.isAlive() && !e.isRemoved() && !e.isDeadOrDying() && !(e instanceof Player p && p.isSpectator());
    }
}
