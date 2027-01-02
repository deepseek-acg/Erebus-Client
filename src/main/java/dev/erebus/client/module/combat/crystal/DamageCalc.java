package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The vanilla damage pipeline of design §2.4, in the server's order (MC ExplosionDamageCalculator.java:31-37,
 * Player.java:705-717, LivingEntity.java:1164-1287 and 1817-1878): raw → difficulty → shield → immunity → hurt window →
 * armour → Resistance → enchantment points. Absorption goes first and health second, so the damage is compared with
 * health + absorption.
 */
public final class DamageCalc {
    private final ExposureCache cache;

    public DamageCalc(ExposureCache cache) {
        this.cache = cache;
    }

    /** Full exposure, a fresh hit, no shield, no rays: an upper bound on {@link #estimate}'s damage. */
    public float bound(Vec3 center, Vec3 feet, Protection p, float hpTotal) {
        return bound(center, feet, p, hpTotal, HurtWindow.NONE, 0);
    }

    /**
     * Full exposure, no shield, no rays, with the hurt window as it stands for a click at {@code clickTick}: an upper bound
     * on {@link #estimate}'s damage for that click. The window matters most right after a weapon hit, when every early
     * break gives up the sword's f; a bound that ignored it would rate every spot as if it landed fresh.
     */
    public float bound(Vec3 center, Vec3 feet, Protection p, float hpTotal, HurtWindow w, int clickTick) {
        if (p.immune()) return 0;
        float f = BlastMath.difficulty(BlastMath.raw(feet.distanceTo(center), 1.0, BlastMath.CRYSTAL_POWER), p.difficulty());
        return reduce(w.applied(f, clickTick), p);
    }

    /**
     * The full pipeline. {@code clickTick} feeds the hurt window; {@code extraSolid} is a block not placed yet (fresh
     * obsidian) or null. The blast's f is after difficulty and shield and before the window and armour: it is what the
     * window compares and remembers.
     */
    public Blast estimate(Vec3 center, Vec3 feet, AABB box, Protection p, HurtWindow w, int clickTick, float hpTotal,
                          @Nullable BlockPos extraSolid) {
        return estimate(center, feet, box, p, w, clickTick, hpTotal, extraSolid, false);
    }

    /**
     * {@link #estimate}; {@code opened}: with the cover gone that a blast there breaks
     * ({@link ExposureCache#openedExposure}).
     */
    Blast estimate(Vec3 center, Vec3 feet, AABB box, Protection p, HurtWindow w, int clickTick, float hpTotal,
                   @Nullable BlockPos extraSolid, boolean opened) {
        boolean fresh = w.freshAt(clickTick);
        double dist = feet.distanceTo(center);
        if (dist > BlastMath.CRYSTAL_POWER * 2) return new Blast(0, 0, fresh, false, false, false);
        double seen = opened ? cache.openedExposure(center, box, extraSolid) : cache.exposure(center, box, extraSolid);
        float f = BlastMath.raw(dist, seen, BlastMath.CRYSTAL_POWER);
        f = BlastMath.difficulty(f, p.difficulty());
        if (p.shieldBlocks(center, feet)) f = 0;
        if (p.immune()) f = 0;
        float damage = f <= 0 ? 0 : reduce(w.applied(f, clickTick), p);
        boolean lethal = damage > 0 && damage >= hpTotal;
        return new Blast(damage, f, fresh, lethal, lethal && p.totem(), lethal && !p.totem());
    }

    /** Armour, then Resistance, then enchantment points (MC LivingEntity.java:1817-1878). */
    static float reduce(float f, Protection p) {
        if (f <= 0) return 0;
        f = BlastMath.armor(f, p.armor(), p.toughness());
        f = BlastMath.resistance(f, p.resistanceAmp());
        if (f <= 0) return 0;
        return Math.max(0, BlastMath.enchant(f, p.epf()));
    }
}
