package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.Difficulty;
import org.jetbrains.annotations.Nullable;

/**
 * The vanilla explosion damage formula and the reductions applied to it, as plain functions. Each step is one line of
 * the server's pipeline, so callers apply them in the server's order: {@link #raw}, {@link #difficulty}, (shield, hurt
 * window), {@link #armor}, {@link #resistance}, {@link #enchant}.
 */
public final class BlastMath {
    /** End crystal explosion power ({@code EndCrystal.hurtServer}, MC EndCrystal.java:94-99). */
    public static final float CRYSTAL_POWER = 6f;

    private BlastMath() {
    }

    /**
     * {@code ExplosionDamageCalculator.getEntityDamageAmount} (MC ExplosionDamageCalculator.java:31-37): 0 when
     * {@code distToFeet > 2·power} (the entity isn't hit at all, ServerExplosion.java:183); otherwise
     * {@code (i²+i)/2·7·2·power + 1} with {@code i = (1 − dist/(2·power))·exposure}. Inside the radius the result is at
     * least 1, even with no exposure.
     */
    public static float raw(double distToFeet, double exposure, float power) {
        double radius = power * 2.0;
        double d = distToFeet / radius;
        if (d > 1.0) return 0f;
        double i = (1.0 - d) * exposure;
        return (float) ((i * i + i) / 2.0 * 7.0 * radius + 1.0);
    }

    /**
     * {@code Player.hurtServer} difficulty scaling (MC Player.java:705-717): PEACEFUL 0, EASY {@code min(f/2+1, f)},
     * NORMAL f, HARD {@code 1.5f}. A null difficulty means a non-player, which is never scaled, and returns f.
     */
    public static float difficulty(float f, @Nullable Difficulty d) {
        if (d == null) return f;
        return switch (d) {
            case PEACEFUL -> 0f;
            case EASY -> Math.min(f / 2f + 1f, f);
            case HARD -> f * 3f / 2f;
            default -> f;
        };
    }

    /**
     * {@code CombatRules.getDamageAfterAbsorb} (MC CombatRules.java:16-30): {@code t = 2 + toughness/4},
     * {@code eff = clamp(armor − f/t, armor·0.2, 20)}, {@code f·(1 − eff/25)}.
     */
    public static float armor(float f, float armor, float toughness) {
        float t = 2f + toughness / 4f;
        float eff = Math.max(armor * 0.2f, Math.min(20f, armor - f / t));
        return f * (1f - eff / 25f);
    }

    /**
     * Resistance ({@code LivingEntity.getDamageAfterMagicAbsorb}, MC LivingEntity.java:1817-1838): an amplifier below 0
     * means no effect; otherwise {@code max(0, f·(25 − 5·(amp+1))/25)}.
     */
    public static float resistance(float f, int amplifier) {
        if (amplifier < 0) return f;
        int j = 25 - (amplifier + 1) * 5;
        return Math.max(f * j / 25f, 0f);
    }

    /** {@code CombatRules.getDamageAfterMagicAbsorb} (MC CombatRules.java:32-35): {@code f·(1 − clamp(epf, 0, 20)/25)}. */
    public static float enchant(float f, int epf) {
        float g = Math.max(0, Math.min(20, epf));
        return f * (1f - g / 25f);
    }
}
