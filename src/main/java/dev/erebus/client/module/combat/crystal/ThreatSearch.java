package dev.erebus.client.module.combat.crystal;

import dev.erebus.client.util.ExplosionDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Predicate;

/**
 * The worst crystal or anchor blast one player could do to another right now, seen from the attacker's eyes. Unlike
 * {@link SpotSearch} it knows no settings and no turning: it asks what is possible, not what a module would pick, and
 * it works for either player and for any place the victim might stand. The attacker is taken to carry everything, since
 * nobody can see their inventory. A worst case, so every hit counts as fresh and unshielded.
 *
 * <p>Pure: it asks for blocks and bodies through {@link World}.
 */
public final class ThreatSearch {
    /** Vanilla reach for blocks and for entities. */
    static final double PLACE_REACH = 4.5, BREAK_REACH = 3.0;
    /** Added to both: where they are reaches us late, and they can step closer before they click. */
    static final double SLACK = 0.5;
    /** Lines drawn for a spot before the search asks again which spot could be the worst. */
    private static final int BATCH = 5;
    private static final Direction[] FACES = Direction.values();

    private ThreatSearch() {
    }

    /** The world around the two players. */
    public interface World {
        /** Obsidian or bedrock. */
        boolean base(BlockPos pos);

        /** Nothing at all: what a crystal needs above its base. */
        boolean air(BlockPos pos);

        /** The charge of the anchor at {@code pos}, or -1 when there is none. */
        int anchorCharge(BlockPos pos);

        /** Air or something a placed block replaces, such as grass or fire. */
        boolean canHoldBlock(BlockPos pos);

        /** A solid block that a block can be placed against. */
        boolean support(BlockPos pos);

        /** Something in the cell that a click lands on and a placed block takes the place of: fire, grass. */
        boolean replaces(BlockPos pos);

        /** Whether somebody other than the victim is in {@code space}; {@code onlyBlocking}: only what blocks. */
        boolean bodyIn(AABB space, boolean onlyBlocking);

        /** Where crystals stand. */
        List<Vec3> crystals();

        /** Whether an anchor explodes in this dimension. */
        boolean anchorsExplode();

        /** Whether nothing but {@code target} itself is in the way from {@code eye} to {@code point}. */
        boolean sees(Vec3 eye, Vec3 point, @Nullable BlockPos target);

        /** {@link ExplosionDamage#open(Vec3, Vec3, BlockPos, BlockPos)}: one line from the body to the blast. */
        boolean open(Vec3 point, Vec3 center, @Nullable BlockPos extraSolid, @Nullable BlockPos ignoredSolid);

        /** Lines drawn through the world so far, which is what a search costs. */
        int rays();
    }

    /**
     * A blast that can be set up. How much of the body it reaches is found line by line: {@link #most} starts at the
     * full blast and drops with every line that is blocked, until all are drawn and it is the real damage.
     */
    private static final class Spot {
        private final Threat.Kind kind;
        private final BlockPos block;
        private final Vec3 center;
        private final double distance;
        private float most;
        private boolean clickable, out;
        private int drawn, blocked;

        private Spot(Threat.Kind kind, BlockPos block, Vec3 center, Vec3 feet, Protection p) {
            this.kind = kind;
            this.block = block;
            this.center = center;
            this.distance = feet.distanceTo(center);
            this.most = damage(1, p);
        }

        private float damage(double exposure, Protection p) {
            return whole(BlastMath.raw(distance, exposure, power(kind)), p);
        }

        /** Draws the next few lines. */
        private void look(World world, List<Vec3> body, Protection p) {
            BlockPos fresh = kind == Threat.Kind.OBSIDIAN ? block : null;
            // an anchor is gone by the time it goes off
            BlockPos gone = kind == Threat.Kind.CHARGED || kind == Threat.Kind.EMPTY_ANCHOR ? block : null;
            for (int i = 0; i < BATCH && drawn < body.size(); i++) {
                if (!world.open(body.get(drawn++), center, fresh, gone)) blocked++;
            }
            most = damage((double) (body.size() - blocked) / body.size(), p);
        }

        private Threat threat() {
            return new Threat(kind, block, center, most);
        }
    }

    /**
     * Always goes on with the spot that could still be the worst, so a shaded one is dropped after a few lines and the
     * first one to be finished at the top is the answer.
     *
     * @param eye       the attacker's eye
     * @param feet      the victim's feet
     * @param box       the victim's body there
     * @param p         how the victim takes a blast
     * @param rayBudget lines it may draw before it stops and says what it left out ({@link Threats#atMost})
     */
    public static Threats search(World world, Vec3 eye, Vec3 feet, AABB box, Protection p, int rayBudget) {
        if (p.immune()) return Threats.NONE;
        List<Spot> found = find(world, eye, feet, box, p, pos -> true);
        List<Vec3> body = spread(ExplosionDamage.samples(box));
        int end = world.rays() + rayBudget;
        List<Spot> ready = found.stream().filter(s -> s.kind.clicks() == 1).toList();
        Spot now = worst(world, eye, ready, body, p, end);
        Spot best = worst(world, eye, found, body, p, end);
        if (best == null) return Threats.NONE;
        // the budget ran out: the best of what was finished, and how bad the rest could still be
        Threat done = best.drawn == body.size() ? best.threat() : finished(found, body);
        return new Threats(done, now == null ? null : now.threat(), best.most);
    }

    /**
     * The most a single click could do there, 0 for nothing. Only standing crystals and charged anchors are looked
     * at, so it is cheap enough to ask for several places. When the budget runs out it is the worst it could still be.
     * The parameters are those of {@link #search}.
     */
    public static float ready(World world, Vec3 eye, Vec3 feet, AABB box, Protection p, int rayBudget) {
        if (p.immune()) return 0;
        List<Spot> found = find(world, eye, feet, box, p, pos -> world.anchorCharge(pos) > 0);
        Spot most = worst(world, eye, found, spread(ExplosionDamage.samples(box)), p, world.rays() + rayBudget);
        return most == null ? 0 : most.most;
    }

    /** The standing crystals, and what could be set up at every block in reach that is {@code worth} a look. */
    private static List<Spot> find(World world, Vec3 eye, Vec3 feet, AABB box, Protection p,
                                   Predicate<BlockPos> worth) {
        List<Spot> found = new ArrayList<>();
        for (Vec3 crystal : world.crystals()) {
            add(found, Threat.Kind.STANDING, BlockPos.containing(crystal).below(), crystal, feet, p);
        }
        double reach = PLACE_REACH + SLACK;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(eye.x - reach, eye.y - reach, eye.z - reach),
                BlockPos.containing(eye.x + reach, eye.y + reach, eye.z + reach))) {
            if (pos.distToCenterSqr(eye) > (reach + 1) * (reach + 1) || !worth.test(pos)) continue;
            collect(world, pos, box, feet, p, found);
        }
        return found;
    }

    /** The worst of {@code spots}, or, once the budget is used up, the one that could still be; null for none. */
    private static @Nullable Spot worst(World world, Vec3 eye, List<Spot> spots, List<Vec3> body,
                                       Protection p, int end) {
        PriorityQueue<Spot> queue = new PriorityQueue<>(Comparator.comparingDouble((Spot s) -> s.most).reversed());
        for (Spot s : spots) if (!s.out) queue.add(s);
        while (!queue.isEmpty()) {
            Spot s = queue.peek();
            if (s.drawn == body.size() || world.rays() >= end) return s;
            queue.poll();
            if (!s.clickable && !canClick(world, eye, s)) {
                s.out = true;
                continue;
            }
            s.clickable = true;
            s.look(world, body, p);
            queue.add(s);
        }
        return null;
    }

    private static @Nullable Threat finished(List<Spot> found, List<Vec3> body) {
        return found.stream().filter(s -> !s.out && s.drawn == body.size())
                .max(Comparator.comparingDouble(s -> s.most)).map(Spot::threat).orElse(null);
    }

    /** The same points with neighbors far apart, so the first few already say something about the whole body. */
    private static List<Vec3> spread(List<Vec3> points) {
        int n = points.size(), step = n % 17 == 0 ? 1 : 17;
        List<Vec3> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(points.get(i * step % n));
        return out;
    }

    /** What could be set up in or on the block at {@code pos}, as far as blocks and bodies go. */
    private static void collect(World world, BlockPos pos, AABB victim, Vec3 feet, Protection p, List<Spot> out) {
        int charge = world.anchorCharge(pos);
        if (charge >= 0) {
            if (world.anchorsExplode()) {
                add(out, charge > 0 ? Threat.Kind.CHARGED : Threat.Kind.EMPTY_ANCHOR, pos, Vec3.atCenterOf(pos), feet,
                        p);
            }
            return;
        }
        if (world.base(pos)) {
            if (crystalFits(world, pos, victim)) {
                add(out, Threat.Kind.CRYSTAL, pos, CrystalEngine.center(pos), feet, p);
            }
            return;
        }
        if (!world.canHoldBlock(pos) || !supported(world, pos)) return;
        AABB cell = new AABB(pos);
        if (victim.intersects(cell) || world.bodyIn(cell, true)) return;
        if (world.anchorsExplode()) add(out, Threat.Kind.ANCHOR, pos, Vec3.atCenterOf(pos), feet, p);
        if (crystalFits(world, pos, victim)) {
            add(out, Threat.Kind.OBSIDIAN, pos, CrystalEngine.center(pos), feet, p);
        }
    }

    private static void add(List<Spot> out, Threat.Kind kind, BlockPos block, Vec3 center, Vec3 feet, Protection p) {
        Spot s = new Spot(kind, block.immutable(), center, feet, p);
        if (s.most > 0) out.add(s);
    }

    private static boolean crystalFits(World world, BlockPos base, AABB victim) {
        AABB column = PlaceRules.crystalColumn(base);
        return world.air(base.above()) && !victim.intersects(column) && !world.bodyIn(column, false);
    }

    private static boolean supported(World world, BlockPos cell) {
        for (Direction d : FACES) if (world.support(cell.relative(d))) return true;
        return false;
    }

    private static float power(Threat.Kind kind) {
        return switch (kind) {
            case STANDING, CRYSTAL, OBSIDIAN -> BlastMath.CRYSTAL_POWER;
            case CHARGED, EMPTY_ANCHOR, ANCHOR -> ExplosionDamage.ANCHOR_POWER;
        };
    }

    /** What a fresh, unshielded hit of {@code raw} takes from somebody, after difficulty and armor. */
    public static float whole(float raw, Protection p) {
        return DamageCalc.reduce(BlastMath.difficulty(raw, p.difficulty()), p);
    }

    /** Whether every click it takes can be made from {@code eye}. */
    private static boolean canClick(World world, Vec3 eye, Spot c) {
        return switch (c.kind) {
            case STANDING -> canHit(world, eye, c.center);
            case CRYSTAL -> canClickBlock(world, eye, c.block) && canHit(world, eye, c.center);
            case OBSIDIAN -> canFill(world, eye, c.block) && canHit(world, eye, c.center);
            case CHARGED, EMPTY_ANCHOR -> canClickBlock(world, eye, c.block);
            case ANCHOR -> canFill(world, eye, c.block);
        };
    }

    /** A crystal standing at {@code feet}: near enough, and its middle or its top in sight. */
    private static boolean canHit(World world, Vec3 eye, Vec3 feet) {
        AABB box = new AABB(feet.x - 1, feet.y, feet.z - 1, feet.x + 1, feet.y + 2, feet.z + 1);
        if (box.distanceToSqr(eye) > (BREAK_REACH + SLACK) * (BREAK_REACH + SLACK)) return false;
        return world.sees(eye, feet.add(0, 1, 0), null) || world.sees(eye, feet.add(0, 1.9, 0), null);
    }

    /** Any face of a block that is there. */
    private static boolean canClickBlock(World world, Vec3 eye, BlockPos block) {
        for (Direction d : FACES) if (canClickFace(world, eye, block, d)) return true;
        return false;
    }

    /** What is in the cell itself, or the face of a block beside it that a block placed there would fill it from. */
    private static boolean canFill(World world, Vec3 eye, BlockPos cell) {
        // fire covers the whole floor of its cell, so a click there lands on the fire and never on the block under it
        if (world.replaces(cell) && near(eye, Vec3.atBottomCenterOf(cell))
                && world.sees(eye, Vec3.atBottomCenterOf(cell), cell)) return true;
        for (Direction d : FACES) {
            BlockPos beside = cell.relative(d);
            if (world.support(beside) && canClickFace(world, eye, beside, d.getOpposite())) return true;
        }
        return false;
    }

    private static boolean canClickFace(World world, Vec3 eye, BlockPos block, Direction face) {
        Vec3 out = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        Vec3 middle = Vec3.atCenterOf(block).add(out.scale(0.5));
        Vec3 line = eye.subtract(middle);
        if (line.dot(out) <= 0) return false; // it faces away
        return near(eye, middle) && world.sees(eye, middle, block);
    }

    private static boolean near(Vec3 eye, Vec3 point) {
        return eye.distanceToSqr(point) <= (PLACE_REACH + SLACK) * (PLACE_REACH + SLACK);
    }
}
