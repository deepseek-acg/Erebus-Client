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

/**
 * The worst crystal or anchor blast one player could do to another right now, seen from the attacker's eyes. Unlike
 * {@link SpotSearch} it knows no settings and no turning: it asks what is possible, not what a module would pick, and it
 * works for either player and for any place the victim might stand. The attacker is taken to carry everything, since
 * nobody can see their inventory. A worst case, so every hit counts as fresh and unshielded.
 *
 * <p>Pure: it asks for blocks and bodies through {@link World}.
 */
public final class ThreatSearch {
    /** Vanilla reach for blocks and for entities. */
    private static final double PLACE_REACH = 4.5, BREAK_REACH = 3.0;
    /** Added to both: where they are reaches us late, and they can step closer before they click. */
    private static final double SLACK = 0.5;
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

        /** Whether somebody other than the victim is in {@code space}; {@code onlyBlocking}: only what stops a block. */
        boolean bodyIn(AABB space, boolean onlyBlocking);

        /** Where crystals stand. */
        List<Vec3> crystals();

        /** Whether an anchor explodes in this dimension. */
        boolean anchorsExplode();

        /** Whether nothing but {@code target} itself is in the way from {@code eye} to {@code point}. */
        boolean sees(Vec3 eye, Vec3 point, @Nullable BlockPos target);

        /** {@link ExplosionDamage#exposure(Vec3, AABB, BlockPos, BlockPos)}. */
        double exposure(Vec3 center, AABB box, @Nullable BlockPos extraSolid, @Nullable BlockPos ignoredSolid);

        /** Lines drawn through the world so far, which is what a search costs. */
        int rays();
    }

    /** A blast that can be set up, and the most it could do if nothing were in its way. */
    private record Candidate(Threat.Kind kind, BlockPos block, Vec3 center, float bound) {
    }

    /**
     * @param eye       the attacker's eye
     * @param feet      the victim's feet
     * @param box       the victim's body there
     * @param p         how the victim takes a blast
     * @param rayBudget lines it may draw before it stops and says what it left out ({@link Threats#atMost})
     */
    public static Threats search(World world, Vec3 eye, Vec3 feet, AABB box, Protection p, int rayBudget) {
        if (p.immune()) return Threats.NONE;
        List<Candidate> found = new ArrayList<>();
        for (Vec3 crystal : world.crystals()) {
            add(found, Threat.Kind.STANDING, BlockPos.containing(crystal).below(), crystal, feet, p);
        }
        double reach = PLACE_REACH + SLACK;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(eye.x - reach, eye.y - reach, eye.z - reach),
                BlockPos.containing(eye.x + reach, eye.y + reach, eye.z + reach))) {
            if (pos.distToCenterSqr(eye) > (reach + 1) * (reach + 1)) continue;
            collect(world, pos, box, feet, p, found);
        }
        // the most promising first, so most of the rest never needs its lines drawn
        found.sort(Comparator.comparingDouble(Candidate::bound).reversed());

        int start = world.rays();
        Threat best = null, now = null;
        float left = 0;
        for (Candidate c : found) {
            boolean oneClick = c.kind.clicks() == 1;
            if (c.bound <= damage(best) && !(oneClick && c.bound > damage(now))) continue;
            if (world.rays() - start >= rayBudget) {
                left = Math.max(left, c.bound);
                continue;
            }
            if (!canClick(world, eye, c)) continue;
            Threat t = new Threat(c.kind, c.block, c.center, rate(world, c, feet, box, p));
            if (t.damage() > damage(best)) best = t;
            if (oneClick && t.damage() > damage(now)) now = t;
        }
        return best == null && left == 0 ? Threats.NONE : new Threats(best, now, Math.max(left, damage(best)));
    }

    private static float damage(@Nullable Threat t) {
        return t == null ? 0 : t.damage();
    }

    /** What could be set up in or on the block at {@code pos}, as far as blocks and bodies go. */
    private static void collect(World world, BlockPos pos, AABB victim, Vec3 feet, Protection p, List<Candidate> out) {
        int charge = world.anchorCharge(pos);
        if (charge >= 0) {
            if (world.anchorsExplode()) {
                add(out, charge > 0 ? Threat.Kind.CHARGED : Threat.Kind.EMPTY_ANCHOR, pos, Vec3.atCenterOf(pos), feet, p);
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

    private static void add(List<Candidate> out, Threat.Kind kind, BlockPos block, Vec3 center, Vec3 feet, Protection p) {
        float bound = damage(center, feet, 1, power(kind), p);
        if (bound > 0) out.add(new Candidate(kind, block.immutable(), center, bound));
    }

    private static boolean crystalFits(World world, BlockPos base, AABB victim) {
        AABB column = PlaceRules.crystalColumn(base);
        return world.air(base.above()) && !victim.intersects(column) && !world.bodyIn(column, false);
    }

    private static boolean supported(World world, BlockPos cell) {
        for (Direction d : FACES) if (world.support(cell.relative(d))) return true;
        return false;
    }

    private static float rate(World world, Candidate c, Vec3 feet, AABB box, Protection p) {
        boolean stands = c.kind == Threat.Kind.CHARGED || c.kind == Threat.Kind.EMPTY_ANCHOR;
        double seen = world.exposure(c.center, box, c.kind == Threat.Kind.OBSIDIAN ? c.block : null,
                stands ? c.block : null); // an anchor is gone by the time it goes off
        return damage(c.center, feet, seen, power(c.kind), p);
    }

    private static float power(Threat.Kind kind) {
        return switch (kind) {
            case STANDING, CRYSTAL, OBSIDIAN -> BlastMath.CRYSTAL_POWER;
            case CHARGED, EMPTY_ANCHOR, ANCHOR -> ExplosionDamage.ANCHOR_POWER;
        };
    }

    /** A fresh, unshielded hit, after difficulty and armor. */
    private static float damage(Vec3 center, Vec3 feet, double exposure, float power, Protection p) {
        float raw = BlastMath.raw(feet.distanceTo(center), exposure, power);
        return DamageCalc.reduce(BlastMath.difficulty(raw, p.difficulty()), p);
    }

    /** Whether every click it takes can be made from {@code eye}. */
    private static boolean canClick(World world, Vec3 eye, Candidate c) {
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

    /** The face of any block beside {@code cell} that a block placed on it would fill {@code cell} from. */
    private static boolean canFill(World world, Vec3 eye, BlockPos cell) {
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
        double reach = PLACE_REACH + SLACK;
        return line.lengthSqr() <= reach * reach && world.sees(eye, middle, block);
    }
}
