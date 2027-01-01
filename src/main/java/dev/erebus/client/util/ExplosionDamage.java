package dev.erebus.client.util;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Estimates explosion damage the way the game computes it: distance falloff times exposure (sampled rays from the
 * entity's hitbox to the blast), difficulty, armor and toughness, Resistance, and Protection / Blast Protection.
 * Ported from Mist's DamageUtil; enchantment levels are read from the armor rather than assumed.
 *
 * <p>Everything about a target that doesn't change from one blast to the next - armor, toughness, Resistance,
 * Protection points, whether the armour has Thorns and the difficulty - is bundled into a {@link Reduction} once, so a spot search that tests
 * hundreds of blocks against the same target doesn't read four armor stacks and the enchantment registry each time.
 * The remaining cost is the ray sampling itself, which is why cheaper callers check {@link #maxDamage} first.
 */
public final class ExplosionDamage {
    /** Respawn anchor explosion power. */
    public static final float ANCHOR_POWER = 5f;
    /** End crystal explosion power. */
    public static final float CRYSTAL_POWER = 6f;

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private ExplosionDamage() {
    }

    /**
     * The part of the damage formula that only depends on the target: the difficulty scaling and the armor,
     * Resistance and Protection reductions, plus whether the worn armour carries Thorns. Build it once per target and
     * reuse it for every candidate spot.
     */
    public record Reduction(float armor, float toughness, float resistance, int protection, boolean thorns, Difficulty difficulty) {
        static Reduction of(LivingEntity target) {
            Minecraft mc = Minecraft.getInstance();
            MobEffectInstance res = target.getEffect(MobEffects.RESISTANCE);
            float resistance = res == null ? 1f : Math.max(0f, 1 - (res.getAmplifier() + 1) * 0.2f);
            Difficulty difficulty = target instanceof Player && mc.level != null ? mc.level.getDifficulty() : null;
            EnchantScan scan = scanArmor(target, mc);
            return new Reduction(target.getArmorValue(), (float) target.getAttributeValue(Attributes.ARMOR_TOUGHNESS),
                    resistance, scan.protection(), scan.thorns(), difficulty);
        }

        /** The same with a Resistance level the client can't see but guesses at; the stronger of the two counts. */
        public Reduction withResistance(int amplifier) {
            float guess = amplifier < 0 ? 1f : Math.max(0f, 1 - (amplifier + 1) * 0.2f);
            return guess >= resistance ? this : new Reduction(armor, toughness, guess, protection, thorns, difficulty);
        }

        /** Damage after difficulty, armor, Resistance and Protection. */
        public float apply(float damage) {
            if (difficulty == Difficulty.PEACEFUL) return 0;
            if (difficulty == Difficulty.EASY) damage = Math.min(damage / 2 + 1, damage);
            if (difficulty == Difficulty.HARD) damage = damage * 3 / 2;
            float f = 2 + toughness / 4;
            float effective = clamp(armor - damage / f, armor * 0.2f, 20f);
            damage *= 1 - effective / 25f;
            damage *= resistance;
            damage *= 1 - Math.min(20, protection) / 25f;
            return Math.max(0, damage);
        }
    }

    /** The target's {@link Reduction}, ready to be passed to the overloads below. */
    public static Reduction reduction(LivingEntity target) {
        return target == null ? null : Reduction.of(target);
    }

    /**
     * @param extraSolid   a block treated as solid (not placed yet), or null
     * @param ignoredSolid a block treated as air (an anchor is removed before its blast), or null
     */
    public static float damage(LivingEntity target, Vec3 center, float power, BlockPos extraSolid, BlockPos ignoredSolid) {
        return damage(target, Vec3.ZERO, center, power, extraSolid, ignoredSolid);
    }

    /** Like {@link #damage(LivingEntity, Vec3, float, BlockPos, BlockPos)} with the target moved by {@code offset} (a prediction). */
    public static float damage(LivingEntity target, Vec3 offset, Vec3 center, float power, BlockPos extraSolid, BlockPos ignoredSolid) {
        if (target == null) return 0;
        return damage(target, offset, center, power, extraSolid, ignoredSolid, reduction(target));
    }

    /** Like {@link #damage(LivingEntity, Vec3, float, BlockPos, BlockPos)} with the reduction already worked out. */
    public static float damage(LivingEntity target, Vec3 center, float power, BlockPos extraSolid, BlockPos ignoredSolid, Reduction reduction) {
        return damage(target, Vec3.ZERO, center, power, extraSolid, ignoredSolid, reduction);
    }

    /** Like {@link #damage(LivingEntity, Vec3, Vec3, float, BlockPos, BlockPos)} with the reduction already worked out. */
    public static float damage(LivingEntity target, Vec3 offset, Vec3 center, float power, BlockPos extraSolid, BlockPos ignoredSolid,
                               Reduction reduction) {
        return rate(target, offset, center, power, extraSolid, ignoredSolid, reduction, false);
    }

    /**
     * Like {@link #damage(LivingEntity, Vec3, float, BlockPos, BlockPos, Reduction)}, but a creative target is rated as if
     * it could be hurt. For a target an aura was told to go for anyway (Target creative): the blast really does
     * nothing to them, but the spot search still needs damage numbers.
     */
    public static float damageIfMortal(LivingEntity target, Vec3 center, float power, BlockPos extraSolid, BlockPos ignoredSolid,
                                       Reduction reduction) {
        return damageIfMortal(target, Vec3.ZERO, center, power, extraSolid, ignoredSolid, reduction);
    }

    /** Like {@link #damage(LivingEntity, Vec3, Vec3, float, BlockPos, BlockPos, Reduction)}, but a creative target is
     * rated as if it could be hurt. */
    public static float damageIfMortal(LivingEntity target, Vec3 offset, Vec3 center, float power, BlockPos extraSolid,
                                       BlockPos ignoredSolid, Reduction reduction) {
        return rate(target, offset, center, power, extraSolid, ignoredSolid, reduction, true);
    }

    /**
     * Like {@link #damage(LivingEntity, Vec3, float, BlockPos, BlockPos, Reduction)} with several blocks treated as solid
     * (blocks not placed yet, e.g. a wall being planned). An empty collection is the world as it is.
     */
    public static float damageWithSolids(LivingEntity target, Vec3 center, float power, java.util.Collection<BlockPos> extraSolids, BlockPos ignoredSolid,
                               Reduction reduction) {
        Minecraft mc = Minecraft.getInstance();
        if (target == null || reduction == null || mc.level == null) return 0;
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) return 0;
        double radius = power * 2;
        double dist = Math.sqrt(target.position().distanceToSqr(center)) / radius;
        if (dist > 1) return 0;
        AABB[] solids = new AABB[extraSolids.size()];
        int i = 0;
        for (BlockPos b : extraSolids) solids[i++] = new AABB(b);
        double exposure = exposure(center, target.getBoundingBox(), solids, ignoredSolid);
        double impact = (1 - dist) * exposure;
        return reduction.apply((float) ((impact * impact + impact) / 2.0 * 7.0 * radius + 1));
    }

    private static float rate(LivingEntity target, Vec3 offset, Vec3 center, float power, BlockPos extraSolid, BlockPos ignoredSolid,
                              Reduction reduction, boolean ifMortal) {
        Minecraft mc = Minecraft.getInstance();
        if (target == null || reduction == null || mc.level == null) return 0;
        if (!ifMortal && target instanceof Player p && (p.isCreative() || p.isSpectator())) return 0;
        return reduction.apply(raw(target, offset, center, power, extraSolid, ignoredSolid));
    }

    /**
     * The blast's damage before difficulty and armor, for a target moved by {@code offset}. What one blast adds on top of
     * another is settled on this, before the armor.
     */
    public static float raw(LivingEntity target, Vec3 offset, Vec3 center, float power, BlockPos extraSolid,
                            BlockPos ignoredSolid) {
        double radius = power * 2;
        double dist = Math.sqrt(target.position().add(offset).distanceToSqr(center)) / radius;
        if (dist > 1) return 0;
        double exposure = exposure(center, target.getBoundingBox().move(offset), extraSolid, ignoredSolid);
        double impact = (1 - dist) * exposure;
        return (float) ((impact * impact + impact) / 2.0 * 7.0 * radius + 1);
    }

    /** Upper bound ignoring blocks (full exposure): cheap pre-check before the ray sampling. */
    public static float maxDamage(LivingEntity target, Vec3 center, float power) {
        return maxDamage(target, center, power, reduction(target));
    }

    /** Upper bound ignoring blocks (full exposure) with the reduction already worked out. */
    public static float maxDamage(LivingEntity target, Vec3 center, float power, Reduction reduction) {
        return maxDamage(target, Vec3.ZERO, center, power, reduction);
    }

    /** Upper bound ignoring blocks (full exposure) for a target moved by {@code offset} (a prediction). */
    public static float maxDamage(LivingEntity target, Vec3 offset, Vec3 center, float power, Reduction reduction) {
        if (target == null || reduction == null) return 0;
        double radius = power * 2;
        double dist = Math.sqrt(target.position().add(offset).distanceToSqr(center)) / radius;
        if (dist > 1) return 0;
        double impact = 1 - dist;
        return reduction.apply((float) ((impact * impact + impact) / 2.0 * 7.0 * radius + 1));
    }

    /** What one pass over the worn armour finds: Protection points against explosions and whether it has Thorns. */
    private record EnchantScan(int protection, boolean thorns) {
    }

    /**
     * One pass over the four armour stacks. Protection points: Protection 1 per level, Blast Protection 2 per level;
     * an opponent's armor that glints but shows no protection is assumed Protection IV (the server hid which
     * enchantment); never for your own armor, where guessing high would under-rate self damage (Anti suicide, Max self
     * damage) for Mending-only gear. Thorns counts only as an enchantment the client can read: a bare glint can be
     * Mending or Protection, and a Thorns hit that really lands is remembered by Crystal Aura as a fallback.
     */
    private static EnchantScan scanArmor(LivingEntity target, Minecraft mc) {
        cacheEnchants(mc);
        int points = 0;
        boolean hasThorns = false;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack stack = target.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            int known = 0;
            if (protection != null) known += EnchantmentHelper.getItemEnchantmentLevel(protection, stack);
            if (blastProtection != null) known += EnchantmentHelper.getItemEnchantmentLevel(blastProtection, stack) * 2;
            if (thornsEnchant != null && EnchantmentHelper.getItemEnchantmentLevel(thornsEnchant, stack) > 0) hasThorns = true;
            if (known == 0 && target != mc.player && (stack.isEnchanted() || stack.hasFoil())) known = 4;
            points += known;
        }
        return new EnchantScan(points, hasThorns);
    }

    // the enchantments the armor is checked for, per registry: looking them up is not free and they never
    // change while a level is loaded, so a spot search looking at hundreds of blocks resolves them once
    private static Object enchantSource;
    private static Holder<Enchantment> protection;
    private static Holder<Enchantment> blastProtection;
    private static Holder<Enchantment> thornsEnchant;

    private static void cacheEnchants(Minecraft mc) {
        if (mc.level == null) return;
        Object source = mc.level.registryAccess();
        if (source == enchantSource) return;
        try {
            var lookup = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            Holder<Enchantment> prot = lookup.getOrThrow(Enchantments.PROTECTION);
            Holder<Enchantment> blast = lookup.getOrThrow(Enchantments.BLAST_PROTECTION);
            // a registry without Thorns must not cost the two above, which every damage estimate rests on
            Holder<Enchantment> th = lookup.get(Enchantments.THORNS).orElse(null);
            protection = prot;
            blastProtection = blast;
            thornsEnchant = th;
            enchantSource = source;
        } catch (Exception e) { // a datapack without them: remember it for this level instead of retrying every ray
            protection = null;
            blastProtection = null;
            thornsEnchant = null;
            enchantSource = source;
        }
    }

    /** Fraction (0..1) of sample points on the box with a clear line to the blast, like the game's exposure. */
    public static double exposure(Vec3 source, AABB box, BlockPos extraSolid, BlockPos ignoredSolid) {
        return exposure(source, box, extraSolid == null ? NO_SOLIDS : new AABB[]{new AABB(extraSolid)}, ignoredSolid);
    }

    private static final AABB[] NO_SOLIDS = new AABB[0];

    /** {@link #exposure(Vec3, AABB, BlockPos, BlockPos)} with any number of extra solid boxes. */
    private static double exposure(Vec3 source, AABB box, AABB[] solids, BlockPos ignoredSolid) {
        double sx = 1.0 / ((box.maxX - box.minX) * 2 + 1);
        double sy = 1.0 / ((box.maxY - box.minY) * 2 + 1);
        double sz = 1.0 / ((box.maxZ - box.minZ) * 2 + 1);
        double ox = (1 - Math.floor(1.0 / sx) * sx) / 2;
        double oz = (1 - Math.floor(1.0 / sz) * sz) / 2;
        if (sx < 0 || sy < 0 || sz < 0) return 0;
        // a crystal sits with its blast centre exactly on the top face of the block it is placed on, so rays end on that
        // block's boundary: only rays that really cross its interior count as shielded

        int seen = 0, total = 0;
        for (double x = 0; x <= 1; x += sx) {
            for (double y = 0; y <= 1; y += sy) {
                for (double z = 0; z <= 1; z += sz) {
                    Vec3 p = new Vec3(lerp(x, box.minX, box.maxX) + ox, lerp(y, box.minY, box.maxY), lerp(z, box.minZ, box.maxZ) + oz);
                    total++;
                    if (open(p, source, solids, ignoredSolid)) seen++;
                }
            }
        }
        return total == 0 ? 0 : (double) seen / total;
    }

    /** One line of {@link #exposure(Vec3, AABB, BlockPos, BlockPos)}: whether the blast reaches this point. */
    public static boolean open(Vec3 point, Vec3 source, BlockPos extraSolid, BlockPos ignoredSolid) {
        return open(point, source, extraSolid == null ? NO_SOLIDS : new AABB[]{new AABB(extraSolid)}, ignoredSolid);
    }

    private static boolean open(Vec3 point, Vec3 source, AABB[] solids, BlockPos ignoredSolid) {
        if (crossesAny(point, source, solids)) return false;
        Minecraft mc = Minecraft.getInstance();
        BlockHitResult hit = mc.level.clip(new ClipContext(point, source, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(ignoredSolid);
    }

    /** The points of the box the game draws its lines to, as {@link #exposure} samples them. */
    public static java.util.List<Vec3> samples(AABB box) {
        double sx = 1.0 / ((box.maxX - box.minX) * 2 + 1);
        double sy = 1.0 / ((box.maxY - box.minY) * 2 + 1);
        double sz = 1.0 / ((box.maxZ - box.minZ) * 2 + 1);
        java.util.List<Vec3> out = new java.util.ArrayList<>();
        if (sx < 0 || sy < 0 || sz < 0) return out;
        double ox = (1 - Math.floor(1.0 / sx) * sx) / 2, oz = (1 - Math.floor(1.0 / sz) * sz) / 2;
        for (double x = 0; x <= 1; x += sx) {
            for (double y = 0; y <= 1; y += sy) {
                for (double z = 0; z <= 1; z += sz) {
                    out.add(new Vec3(lerp(x, box.minX, box.maxX) + ox, lerp(y, box.minY, box.maxY),
                            lerp(z, box.minZ, box.maxZ) + oz));
                }
            }
        }
        return out;
    }

    private static boolean crossesAny(Vec3 a, Vec3 b, AABB[] boxes) {
        for (AABB box : boxes) if (crosses(a, b, box)) return true;
        return false;
    }

    /** Whether the segment {@code a -> b} passes through the interior of {@code box} (boundary touches don't count). */
    private static boolean crosses(Vec3 a, Vec3 b, AABB box) {
        double t0 = 0, t1 = 1;
        double[] dir = {b.x - a.x, b.y - a.y, b.z - a.z};
        double[] start = {a.x, a.y, a.z};
        double[] lo = {box.minX, box.minY, box.minZ};
        double[] hi = {box.maxX, box.maxY, box.maxZ};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(dir[i]) < 1e-9) {
                if (start[i] <= lo[i] || start[i] >= hi[i]) return false;
                continue;
            }
            double ta = (lo[i] - start[i]) / dir[i], tb = (hi[i] - start[i]) / dir[i];
            if (ta > tb) { double t = ta; ta = tb; tb = t; }
            t0 = Math.max(t0, ta);
            t1 = Math.min(t1, tb);
            if (t0 >= t1) return false;
        }
        // the blast centre lies on the top face of the block it was placed on: a ray that only touches that face must not
        // count. Rounding makes that touch look a hair long, so ask for a real length inside the block
        return t1 - t0 > 1e-4;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double lerp(double t, double a, double b) {
        return a + (b - a) * t;
    }
}
