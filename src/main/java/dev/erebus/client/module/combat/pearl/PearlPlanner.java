package dev.erebus.client.module.combat.pearl;

import dev.erebus.client.module.combat.bow.BowAim;
import dev.erebus.client.module.combat.bow.Futures;
import dev.erebus.client.module.combat.pearl.PearlRules.Drop;
import dev.erebus.client.module.combat.pearl.PearlRules.Kit;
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
 * Which way to throw an ender pearl to get to an opponent. Throws are flown with {@link PearlPhysics} through the real
 * blocks and entities, against each place the opponent may be by then ({@link Futures}, the guesses bows are aimed
 * with), and each is judged by {@link PearlRules}: a chase by how soon it has you next to them, with the walk around
 * any wall in between ({@link WalkField}), and a mace drop by whether it hits them high enough up for a smash on the
 * way down.
 *
 * <p>A landing is thrown out when it isn't safe: no floor within a few blocks, lava, fire, cobwebs, powder snow, inside
 * blocks, a fall or the pearl's own damage you wouldn't survive, a crystal the pearl would set off or that could kill
 * you there.
 *
 * <p>The quickest looking throws are flown first, and one is dropped the moment it can't beat the best so far, so in
 * the open the search is over within a tick; behind walls it goes on over a few. The best few are then moved about in
 * ever smaller steps, and judged on the game's random spread as well.
 */
public final class PearlPlanner {
    /**
     * What the module's settings ask for.
     *
     * @param wantedFall the fall to smash with, and {@code density} the mace's enchantment level
     */
    public record Options(Kit kit, int maxTicks, float minHealthAfter, boolean avoidCrystals, double wantedFall,
                          int density) {
    }

    /**
     * Where a throw comes down.
     *
     * @param feet   where the pearl puts you, before any fall
     * @param cost   {@link PearlRules}' count, over everywhere they may be and the pearl's spread
     * @param away   blocks between you and them then
     * @param chance how likely the landing brings a smash, for a mace drop
     * @param fall   how far you will have fallen at that smash
     */
    public record Landing(Vec3 feet, int ticks, double cost, double away, double chance, double fall) {
    }

    /** A throw: the view to throw from, and where it lands. */
    public record Plan(float yaw, float pitch, Landing landing, double[] path) {
    }

    /** What throws that don't work out cost: nothing usable is worse. */
    private static final double WASTED = 90;
    /** A throw with this much of its chances wasted is no throw. */
    private static final double MOST_WASTED = 0.4;
    /** How much worse than the best so far a throw may look and still be worth a closer look. */
    private static final double SLACK = 5;
    /** How far below the landing the floor may be before it is a fall we refuse. */
    private static final double MAX_DROP = 6;
    /** How much nearer a throw has to bring you. */
    private static final double GAIN = 2;
    /** A walk nobody can make counts as this many blocks more. */
    private static final double NO_WAY = 14;
    /** Kept off the reach, for the ticks between where you see them and where they are. */
    private static final double REACH_MARGIN = 0.15;
    /** The most someone's own running can close the distance to a pearl in a tick. */
    private static final double THEIR_SPEED = 0.3;
    private static final int FIELD = 12;
    private static final int KEEP = 6, REFINE = 4;
    /** A smash this likely is not worth a longer search. */
    private static final double SURE = 0.75;
    /** Where on them the first throws are aimed, as a part of their height: a mace drop wants to come out over them. */
    private static final double[] BODY = {0.5, 0.05}, OVER = {0.9, 1.05, 1.15};

    private static final Minecraft mc = Minecraft.getInstance();

    private final LivingEntity target;
    private final Options opt;
    private final BowAim aim;
    private final Level level;
    private final LocalPlayer player;

    // the thrower, the opponent and the world as they are now: read again by refresh()
    private double eyeX, eyeY, eyeZ;
    private double knownX, knownY, knownZ;
    private double driftX, driftZ;
    private boolean onGround;
    private float health;
    private ExplosionDamage.Reduction selfRed;
    private final List<Entity> hittable = new ArrayList<>();
    private final List<EndCrystal> crystals = new ArrayList<>();
    private List<Futures.Path> paths = List.of();
    private int lead;
    private double wide, tall;
    private WalkField field;
    private BlockPos fieldAt;
    private Vec3 fieldFrom;
    private double nowAway;
    private final Map<BlockPos, Boolean> solid = new HashMap<>();

    // the search
    private final List<float[]> throwsLeft = new ArrayList<>();
    private int next;
    private final List<Plan> found = new ArrayList<>();
    private double bar = Double.POSITIVE_INFINITY;
    /** The shortest flight of a throw that does what it is for. */
    private int quickest = Integer.MAX_VALUE;
    private Plan best;
    private boolean done;

    /** @param aim what has been watching the opponent, for where they are heading */
    public PearlPlanner(LivingEntity target, Options opt, BowAim aim) {
        this.target = target;
        this.opt = opt;
        this.aim = aim;
        this.player = mc.player;
        this.level = player.level();
        refresh();
        lineUp();
    }

    /** Reads you, the opponent and the entities around again. */
    private void refresh() {
        eyeX = player.getX();
        eyeY = player.getEyeY() - PearlPhysics.EYE_DROP;
        eyeZ = player.getZ();
        // the server adds the movement of our last move packet (getKnownMovement)
        knownX = player.getX() - player.xo;
        knownY = player.getY() - player.yo;
        knownZ = player.getZ() - player.zo;
        driftX = player.getDeltaMovement().x;
        driftZ = player.getDeltaMovement().z;
        onGround = player.onGround();
        health = player.getHealth() + player.getAbsorptionAmount();
        selfRed = ExplosionDamage.reduction(player);
        wide = target.getBbWidth() / 2;
        tall = target.getBbHeight();
        solid.clear();
        hittable.clear();
        crystals.clear();
        double reachOut = Math.max(64, player.distanceTo(target) + 32);
        for (Entity e : level.getEntities(player, player.getBoundingBox().inflate(reachOut))) {
            if (e.isSpectator() || !e.isAlive() || e == target) continue;
            if (e instanceof EndCrystal c) crystals.add(c);
            if (e.canBeHitByProjectile() && !e.isPassengerOfSameVehicle(player)) hittable.add(e);
        }
        BowAim.Forecast f = aim.forecast(target, opt.maxTicks() + 20);
        if (f != null) {
            paths = f.paths();
            lead = f.lead();
        } else {
            paths = List.of(straightOn(opt.maxTicks() + 20));
            lead = 0;
        }
        measureWalks();
    }

    /** Where someone not watched long enough is heading: the way they last moved, for half a second, on this floor. */
    private Futures.Path straightOn(int ticks) {
        double vx = target.getX() - target.xo, vz = target.getZ() - target.zo;
        double h = Math.hypot(vx, vz);
        if (h > 0.35) {
            vx *= 0.35 / h;
            vz *= 0.35 / h;
        }
        double[] x = new double[ticks + 1], y = new double[ticks + 1], z = new double[ticks + 1];
        for (int i = 0; i <= ticks; i++) {
            Vec3 o = new Vec3(vx * Math.min(i, 10), 0, vz * Math.min(i, 10));
            boolean open = level.noBlockCollision(target, target.getBoundingBox().move(o));
            x[i] = open || i == 0 ? target.getX() + o.x : x[i - 1];
            y[i] = target.getY();
            z[i] = open || i == 0 ? target.getZ() + o.z : z[i - 1];
        }
        return new Futures.Path("straight", 1, x, y, z, false);
    }

    /** The walks to where they will most likely be when the pearl comes down, and how far you are from there now. */
    private void measureWalks() {
        Futures.Path likely = paths.get(0);
        for (Futures.Path p : paths) if (p.weight() > likely.weight()) likely = p;
        double far = Math.hypot(target.getX() - eyeX, target.getZ() - eyeZ);
        int at = tick(likely, (int) Math.ceil(far / 1.4));
        fieldFrom = new Vec3(likely.x()[at], likely.y()[at], likely.z()[at]);
        BlockPos cell = BlockPos.containing(fieldFrom.x, fieldFrom.y + 0.01, fieldFrom.z);
        if (!cell.equals(fieldAt)) {
            fieldAt = cell;
            field = WalkField.around(cell.getX(), cell.getY(), cell.getZ(), FIELD, this::solid);
        }
        nowAway = fieldFrom.distanceTo(player.position()) + detour(player.position());
    }

    private boolean solid(int x, int y, int z) {
        return solid.computeIfAbsent(new BlockPos(x, y, z),
                p -> !level.getBlockState(p).getCollisionShape(level, p).isEmpty());
    }

    // =====================================================================================================
    // Results
    // =====================================================================================================

    /** The best throw found, or the best so far; null for none. */
    public Plan best() {
        if (best != null || found.isEmpty()) return best;
        return found.stream().min(Comparator.comparingDouble((Plan p) -> p.landing().cost())).orElse(null);
    }

    /**
     * Whether throwing {@code p} leaves you nearer to them than you are, on foot: a pearl that doesn't is wasted. For a
     * mace drop the smash is the point, from however near.
     */
    public boolean worthIt(Plan p) {
        return p.landing().chance() > 0 || p.landing().away() + GAIN <= nowAway;
    }

    // =====================================================================================================
    // The search
    // =====================================================================================================

    /** Every throw there is to try, the quickest looking ones first. */
    private void lineUp() {
        double dx = fieldFrom.x - eyeX, dz = fieldFrom.z - eyeZ;
        double far = Math.hypot(dx, dz);
        float ahead = (float) Math.toDegrees(Math.atan2(-dx, dz));
        // near someone there are ways around them from wide angles; far off only a narrow cone is any use
        double span = Math.clamp(Math.toDegrees(Math.atan2(7, Math.max(0.5, far))) + 8, 16.0, 80.0);
        for (double off = 0; off <= span; off += off < 6 ? 2 : 4) {
            for (int side = off == 0 ? 1 : -1; side <= 1; side += 2) {
                for (float pitch = -87; pitch <= 75; pitch += 2.5f) {
                    throwsLeft.add(new float[]{Mth.wrapDegrees(ahead + (float) (off * side)), pitch});
                }
            }
        }
        throwsLeft.sort(Comparator.comparingDouble((float[] a) -> {
            double across = PearlPhysics.SPEED * Math.cos(Math.toRadians(a[1]));
            return far / Math.max(0.05, across) + 0.15 * Math.abs(Mth.wrapDegrees(a[0] - ahead));
        }));
    }

    /** Goes on with the search for up to {@code budgetNanos}; true once it is finished. */
    public boolean step(long budgetNanos) {
        if (done) return true;
        long end = System.nanoTime() + budgetNanos;
        if (next == 0) {
            straight();
            for (Plan p : top(REFINE)) improve(p, 1.2f);
            best = judge(top(KEEP));
            if (best != null && good(best)) { // nothing in the way: there is no better one to look for
                done = true;
                return true;
            }
            best = null;
        }
        while (next < throwsLeft.size()) {
            float[] a = throwsLeft.get(next++);
            if (tooSlow(a)) continue;
            consider(a[0], a[1]);
            if ((next & 15) == 0 && System.nanoTime() > end) return false;
        }
        for (Plan p : top(REFINE)) improve(p, 1.2f);
        best = judge(top(KEEP));
        done = true;
        return true;
    }

    /** Whether a throw does all that can be asked of one: a chase that lands next to them, or a sure enough smash. */
    private boolean good(Plan p) {
        Landing l = p.landing();
        return opt.kit() == Kit.MACE ? l.chance() >= SURE : l.cost() <= l.ticks() + 3 && l.ticks() <= quickest;
    }

    /**
     * The throws straight at them: for each place they may be by then, the flat arc to their body and the one just
     * over their head. In the open one of these is as good as it gets, and the search starts from them.
     */
    private void straight() {
        for (Futures.Path p : paths) {
            for (double height : opt.kit() == Kit.MACE ? OVER : BODY) {
                float[] a = null;
                int ticks = 0;
                for (int i = 0; i < 4; i++) { // where they are goes by the flight, and the flight by where they are
                    int k = tick(p, ticks);
                    a = arc(p.x()[k], p.y()[k] + tall * height, p.z()[k]);
                    if (a == null) break;
                    ticks = (int) a[2];
                }
                if (a != null) consider(a[0], a[1]);
            }
        }
    }

    /** The flat arc from here through a point, as {yaw, pitch, ticks}, blocks left aside; null out of range. */
    private float[] arc(double x, double y, double z) {
        float yaw = (float) Math.toDegrees(Math.atan2(-(x - eyeX), z - eyeZ));
        double far = Math.hypot(x - eyeX, z - eyeZ);
        double low = 85, high = -42; // from straight down to where a pearl flies the furthest, higher all the way
        double[] at = through(yaw, (float) high, far);
        if (at == null || at[0] < y) return null;
        for (int i = 0; i < 14; i++) {
            double mid = (low + high) / 2;
            double[] m = through(yaw, (float) mid, far);
            if (m == null || m[0] < y) {
                low = mid;
            } else {
                high = mid;
                at = m;
            }
        }
        return new float[]{Mth.wrapDegrees(yaw), (float) high, (float) at[1]};
    }

    /** How high a throw is {@code far} blocks from here, and after how many ticks: {y, ticks}, or null for never. */
    private double[] through(float yaw, float pitch, double far) {
        double[] v = PearlPhysics.launch(yaw, pitch, 0, 0, knownX, knownY, knownZ, onGround);
        double x = 0, y = eyeY, z = 0;
        for (int t = 1; t <= opt.maxTicks(); t++) {
            v[1] -= PearlPhysics.GRAVITY;
            for (int i = 0; i < 3; i++) v[i] *= PearlPhysics.AIR_DRAG;
            double before = Math.hypot(x, z), above = y;
            x += v[0];
            y += v[1];
            z += v[2];
            double now = Math.hypot(x, z);
            if (now >= far) return new double[]{above + (y - above) * (far - before) / Math.max(1e-9, now - before), t};
            if (y < eyeY - 64) return null;
        }
        return null;
    }

    /** Whether a throw this high takes far longer than one that gets there: nothing it could do makes up for that. */
    private boolean tooSlow(float[] a) {
        if (quickest == Integer.MAX_VALUE) return false;
        double far = Math.hypot(fieldFrom.x - eyeX, fieldFrom.z - eyeZ) - PearlRules.NEAR;
        return PearlRules.flight(far, PearlPhysics.SPEED * Math.cos(Math.toRadians(a[1]))) > quickest * 1.4 + 5;
    }

    private Plan consider(float yaw, float pitch) {
        Plan p = fly(yaw, pitch, 0, 0, false);
        if (p == null) return null;
        found.add(p);
        Landing l = p.landing();
        boolean there = opt.kit() == Kit.MACE ? l.chance() > 0.6 : l.away() < 4;
        if (there) quickest = Math.min(quickest, l.ticks());
        bar = Math.min(bar, p.landing().cost() + SLACK);
        return p;
    }

    /** The {@code n} best throws found that come down in different places. */
    private List<Plan> top(int n) {
        List<Plan> sorted = new ArrayList<>(found);
        sorted.sort(Comparator.comparingDouble((Plan p) -> p.landing().cost()));
        List<Plan> out = new ArrayList<>();
        for (Plan p : sorted) {
            if (out.size() == n) break;
            if (out.stream().noneMatch(o -> o.landing().feet().distanceToSqr(p.landing().feet()) < 0.4)) out.add(p);
        }
        return out;
    }

    /** Moves a throw about in smaller and smaller steps for as long as that makes it better. */
    private Plan improve(Plan from, float step) {
        Plan top = from;
        for (float s = step; s > 0.1f; s /= 2) {
            Plan at = top;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dp = -1; dp <= 1; dp++) {
                    if (dy == 0 && dp == 0) continue;
                    Plan p = consider(Mth.wrapDegrees(at.yaw() + dy * s), Math.clamp(at.pitch() + dp * s, -90f, 90f));
                    if (p != null && p.landing().cost() < top.landing().cost()) top = p;
                }
            }
        }
        return top;
    }

    /** The best of these with the pearl's spread counted in, or null when none survives it. */
    private Plan judge(List<Plan> plans) {
        Plan top = null;
        for (Plan p : plans) {
            Plan q = judged(p.yaw(), p.pitch());
            if (q != null && (top == null || q.landing().cost() < top.landing().cost())) top = q;
        }
        return top;
    }

    /** One throw with the game's spread counted in, or null when too much of it goes nowhere. */
    private Plan judged(float yaw, float pitch) {
        bar = Double.POSITIVE_INFINITY; // nothing is cut short: each part of the spread has its say
        Plan aimed = fly(yaw, pitch, 0, 0, true);
        if (aimed == null) return null;
        double cost = 0, away = 0, chance = 0, wasted = 0;
        for (double[] s : PearlRules.SPREAD) {
            Plan p = s[0] == 0 && s[1] == 0 ? aimed : fly(yaw, pitch, s[0], s[1], false);
            cost += s[2] * (p == null ? WASTED : p.landing().cost());
            away += s[2] * (p == null ? nowAway : p.landing().away());
            chance += s[2] * (p == null ? 0 : p.landing().chance());
            if (p == null) wasted += s[2];
        }
        if (wasted > MOST_WASTED) return null;
        Landing l = aimed.landing();
        return new Plan(yaw, pitch, new Landing(l.feet(), l.ticks(), cost, away, chance, l.fall()), aimed.path());
    }

    /**
     * The plan as things are by now: you and the opponent have moved while the camera turned, so the throw is lined up
     * again from here. Null when it no longer lands anywhere usable.
     */
    public Plan follow(Plan plan) {
        refresh();
        found.clear();
        bar = Double.POSITIVE_INFINITY;
        quickest = Integer.MAX_VALUE;
        consider(plan.yaw(), plan.pitch());
        straight(); // they may have turned around: then the best throw isn't next to the old one
        for (Plan p : top(2)) improve(p, 1f);
        return judge(top(3));
    }

    /** What the server would make of a throw from exactly this view, this tick; null when it goes nowhere usable. */
    public Plan from(float yaw, float pitch) {
        return judged(yaw, pitch);
    }

    // =====================================================================================================
    // One throw
    // =====================================================================================================

    /**
     * Flies one throw from where you are and judges it against everywhere they may be. Null when it goes nowhere
     * usable, or can't come out better than what was found already.
     */
    private Plan fly(float yaw, float pitch, double spreadA, double spreadB, boolean keep) {
        double[] v = PearlPhysics.launch(yaw, pitch, spreadA, spreadB, knownX, knownY, knownZ, onGround);
        Air air = new Air();
        PearlPhysics.Flight f = PearlPhysics.fly(eyeX, eyeY, eyeZ, v, opt.maxTicks(), air, true);
        double cost = 0, away = 0, chance = 0, fall = 0, wasted = 0, most = -1;
        Vec3 feet = null;
        int ticks = 0;
        double[] at = f.path();
        for (int i = 0; i < paths.size(); i++) {
            Futures.Path p = paths.get(i);
            int hit = air.hits[i];
            boolean lands = hit > 0 || f.landed() && !air.crystal;
            Judged j = null;
            if (lands) {
                int t = hit > 0 ? hit : f.ticks();
                Vec3 tele = new Vec3(at[(t - 1) * 3], at[(t - 1) * 3 + 1], at[(t - 1) * 3 + 2]);
                j = judge(p, tele, t);
                if (j != null && p.weight() > most) {
                    most = p.weight();
                    feet = j.spot().at();
                    ticks = t;
                    fall = j.drop() == null ? 0 : j.drop().fall();
                }
            }
            if (j == null) wasted += p.weight();
            cost += p.weight() * (j == null ? WASTED : j.cost());
            away += p.weight() * (j == null ? nowAway : j.away());
            if (j != null && j.drop() != null) chance += p.weight();
        }
        if (feet == null || wasted > MOST_WASTED) return null;
        double[] path = keep ? java.util.Arrays.copyOf(at, Math.min(at.length, (ticks + 1) * 3)) : null;
        return new Plan(yaw, pitch, new Landing(feet, ticks, cost, away, chance, fall), path);
    }

    private record Judged(Spot spot, double cost, double away, Drop drop) {
    }

    /** A landing after {@code ticks} with them on this path, or null when it isn't safe. */
    private Judged judge(Futures.Path p, Vec3 tele, int ticks) {
        Spot s = spots.computeIfAbsent(tele, this::spot);
        if (s.why() != null) return null;
        float taken = PearlPhysics.LANDING_DAMAGE + (float) Math.max(0, Math.ceil(s.at().y - s.floor() - 3));
        if (health - taken < opt.minHealthAfter()) return null;
        if (s.threat() >= health - taken - 1) return null;
        int k = tick(p, ticks);
        double away = Math.hypot(s.at().x - p.x()[k], s.at().z - p.z()[k]);
        double high = s.floor() - p.y()[k];
        away = Math.max(away, Math.abs(high) - 1);
        double detour = detour(new Vec3(s.at().x, s.floor(), s.at().z));
        if (opt.kit() == Kit.CHASE) {
            // a long drop after the landing is time spent in the air
            double air = Math.max(0, Math.sqrt(2 * (s.at().y - s.floor()) / 0.08) - 7);
            return new Judged(s, PearlRules.chaseCost(ticks, away, detour) + air, away + detour, null);
        }
        double eye = player.getEyeHeight();
        Drop drop = PearlRules.drop(s.at().x, s.at().y, s.at().z, driftX, driftZ, s.floor(), eye, opt.wantedFall(),
                player.entityInteractionRange() - REACH_MARGIN, (x, y, z, n) -> {
                    int q = tick(p, ticks + n);
                    return Math.sqrt(box(p, q, 0).distanceToSqr(new Vec3(x, y, z)));
                });
        if (drop != null && detour > 1
                && !sees(s.at().add(0, eye - drop.fall(), 0), p, tick(p, ticks + drop.ticks()))) {
            drop = null; // next to them, with a wall between
        }
        return new Judged(s, PearlRules.smashCost(ticks, drop, opt.density(), away, detour), away + detour, drop);
    }

    /** Their tick {@code k} after the throw, on a path that starts at the newest position the server sent. */
    private int tick(Futures.Path p, int k) {
        return Math.min(p.x().length - 1, lead + k);
    }

    private AABB box(Futures.Path p, int k, double margin) {
        return new AABB(p.x()[k] - wide, p.y()[k], p.z()[k] - wide, p.x()[k] + wide, p.y()[k] + tall, p.z()[k] + wide)
                .inflate(margin);
    }

    private boolean sees(Vec3 eye, Futures.Path p, int k) {
        for (double f : new double[]{0.9, 0.5}) {
            Vec3 to = new Vec3(p.x()[k], p.y()[k] + tall * f, p.z()[k]);
            if (level.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    CollisionContext.empty())).getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    /** How much further than a straight line it is to walk to them from here, in blocks. */
    private double detour(Vec3 feet) {
        double straight = Math.hypot(feet.x - fieldFrom.x, feet.z - fieldFrom.z);
        BlockPos at = BlockPos.containing(feet.x, feet.y + 0.01, feet.z);
        double walk = Double.POSITIVE_INFINITY;
        // over an edge the block under the middle of the feet may be the one beside the floor
        for (double[] d : new double[][]{{0, 0}, {0.3, 0}, {-0.3, 0}, {0, 0.3}, {0, -0.3}}) {
            walk = Math.min(walk, field.at(Mth.floor(feet.x + d[0]), at.getY(), Mth.floor(feet.z + d[1])));
        }
        // walks go from block to block: up to a block and a half longer or shorter than the way they stand for
        if (walk < Double.POSITIVE_INFINITY) return Math.max(0, walk - straight * 1.09 - 1.5);
        return straight > FIELD - 1 ? 0 : NO_WAY; // past the field there is no telling, and the distance says enough
    }

    // =====================================================================================================
    // Where a pearl can put you
    // =====================================================================================================

    /**
     * What a pearl that ends here does with you.
     *
     * @param at     where you come out, pushed clear of the blocks around
     * @param floor  the floor you then fall to
     * @param threat the worst standing crystal there
     * @param why    what is wrong with it, or null
     */
    private record Spot(Vec3 at, double floor, float threat, String why) {
    }

    private final Map<Vec3, Spot> spots = new HashMap<>();

    private Spot spot(Vec3 tele) {
        if (!level.hasChunkAt(BlockPos.containing(tele))) return new Spot(tele, 0, 0, "unloaded chunk");
        float w = player.getBbWidth() / 2, h = player.getBbHeight();
        AABB body = new AABB(tele.x - w, tele.y, tele.z - w, tele.x + w, tele.y + h, tele.z + w);
        AABB free = null;
        // the teleport puts you there anyway: the client pushes you sideways out of a wall, and a head in a ceiling
        // falls out of it; nothing lifts you, so only those shifts count
        outer:
        for (double dy : new double[]{0, -0.5, -1.0}) {
            for (double[] d : new double[][]{{0, 0}, {0.32, 0}, {-0.32, 0}, {0, 0.32}, {0, -0.32}, {0.32, 0.32},
                    {0.32, -0.32}, {-0.32, 0.32}, {-0.32, -0.32}}) {
                AABB b = body.move(d[0], dy, d[1]);
                if (level.noBlockCollision(player, b)) {
                    free = b;
                    break outer;
                }
            }
        }
        if (free == null) return new Spot(tele, 0, 0, "inside blocks");
        double drop = Shapes.collide(Direction.Axis.Y, free,
                level.getBlockCollisions(null, free.expandTowards(0, -MAX_DROP, 0)), -MAX_DROP);
        Vec3 at = new Vec3((free.minX + free.maxX) / 2, free.minY, (free.minZ + free.maxZ) / 2);
        if (drop <= -MAX_DROP + 1e-4) return new Spot(at, 0, 0, "no floor under the landing");
        double floor = free.minY + drop;
        String hazard = hazard(new Vec3(at.x, floor, at.z), w, h);
        float threat = 0;
        if (hazard == null && opt.avoidCrystals()) {
            Vec3 off = new Vec3(at.x, floor, at.z).subtract(player.position());
            for (EndCrystal c : crystals) {
                if (c.position().distanceToSqr(at) > 13 * 13) continue;
                threat = Math.max(threat, ExplosionDamage.damage(player, off, c.position(),
                        ExplosionDamage.CRYSTAL_POWER, null, null, selfRed));
            }
        }
        return new Spot(at, floor, threat, hazard);
    }

    /** Something at the landing you wouldn't want to stand in or on, or null. */
    private String hazard(Vec3 feet, float w, float h) {
        AABB box = new AABB(feet.x - w, feet.y, feet.z - w, feet.x + w, feet.y + h, feet.z + w).inflate(0.05);
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 0.5, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            BlockState s = level.getBlockState(p);
            if (s.getFluidState().is(FluidTags.LAVA)) return "lava";
            if (s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE)
                    || (s.getBlock() instanceof CampfireBlock && CampfireBlock.isLitCampfire(s))) return "fire";
            if (s.is(Blocks.COBWEB)) return "a cobweb";
            if (s.is(Blocks.POWDER_SNOW)) return "powder snow";
            if (s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE)) {
                return "a block that hurts";
            }
            if (p.getY() < feet.y - 0.01 && s.is(Blocks.MAGMA_BLOCK)) return "magma";
        }
        return null;
    }

    // =====================================================================================================
    // The world, as the pearl sees it
    // =====================================================================================================

    /**
     * Block colliders through the game's own ray, then every entity a pearl can hit, with the tick's margin. The
     * opponent is somewhere else on each path, so the pearl flies on to the blocks and notes the tick it would have hit them
     * on each.
     */
    private final class Air implements PearlPhysics.World {
        boolean crystal;
        /** The tick the pearl hits them, per path; 0 for not yet. */
        final int[] hits = new int[paths.size()];
        private int tick;

        @Override
        public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
            this.tick = tick;
            double dx = tx - fx, dy = ty - fy, dz = tz - fz;
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-9) return -1;
            Vec3 from = new Vec3(fx, fy, fz), to = new Vec3(tx, ty, tz);
            BlockHitResult b = level.clipIncludingBorder(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            double first = b.getType() == HitResult.Type.MISS ? 2 : b.getLocation().distanceTo(from) / len;
            Entity met = null;
            double margin = PearlPhysics.entityMargin(tick);
            AABB sweep = new AABB(fx, fy, fz, tx, ty, tz).inflate(1.0);
            for (Entity e : hittable) {
                AABB box = e.getBoundingBox();
                if (!box.intersects(sweep)) continue;
                double t = enters(from, dx, dy, dz, box.inflate(margin));
                if (t >= 0 && t < first) {
                    first = t;
                    met = e;
                }
            }
            for (int i = 0; i < hits.length; i++) {
                if (hits[i] > 0) continue;
                AABB box = box(paths.get(i), PearlPlanner.this.tick(paths.get(i), tick), margin);
                if (!box.intersects(sweep)) continue;
                double t = enters(from, dx, dy, dz, box);
                if (t >= 0 && t < first) hits[i] = tick;
            }
            if (first > 1) return -1;
            if (met instanceof EndCrystal) crystal = true; // a pearl's hit sets a crystal off
            return first;
        }

        private static double enters(Vec3 from, double dx, double dy, double dz, AABB in) {
            return PearlPhysics.segmentBox(from.x, from.y, from.z, dx, dy, dz, in.minX, in.minY, in.minZ, in.maxX,
                    in.maxY, in.maxZ);
        }

        @Override
        public boolean water(double x, double y, double z) {
            return level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);
        }

        /** Whether the pearl has hit them wherever they are, is far below them, or can't beat the best throw. */
        @Override
        public boolean pointless(double x, double y, double z, double vx, double vy, double vz) {
            double near = Double.POSITIVE_INFINITY;
            for (int i = 0; i < hits.length; i++) {
                if (hits[i] > 0) continue;
                Futures.Path p = paths.get(i);
                int k = PearlPlanner.this.tick(p, tick);
                near = Math.min(near, Math.hypot(x - p.x()[k], z - p.z()[k]));
            }
            if (near == Double.POSITIVE_INFINITY || y < fieldFrom.y - 12 && vy < 0) return true;
            if (bar == Double.POSITIVE_INFINITY) return false;
            double across = Math.hypot(vx, vz) + THEIR_SPEED;
            double least = opt.kit() == Kit.CHASE ? PearlRules.chaseBound(tick, near, across)
                    : PearlRules.smashBound(tick, near, across, Math.max(0, -vy) + PearlPhysics.GRAVITY * near / across,
                    opt.density());
            for (int hit : hits) if (hit > 0) return false; // part of it is settled: see the rest of it out
            return least > bar;
        }
    }

    /** Whether this is someone a pearl plan is for (alive, not spectating). */
    public static boolean plannable(LivingEntity e) {
        return e != null && e.isAlive() && !e.isRemoved() && !e.isDeadOrDying()
                && !(e instanceof Player p && p.isSpectator());
    }
}
