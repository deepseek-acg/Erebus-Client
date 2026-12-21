package dev.erebus.client.module.combat.crystal;

/**
 * Pure: the self-damage limits of Crystal Aura (design §2.6). An opponent with Thorns damages us every time our weapon
 * hit opens the aura, so their self-damage limits get a small allowance: the Thorns hit has already taken health, and
 * the strict limits would otherwise refuse every spot once that chip damage lowers health. The allowance is small and
 * still refuses any blast that could kill us.
 */
public final class SelfDamage {
    /** Extra damage allowed over Max self damage against a target with Thorns, in half-hearts (one heart). */
    public static final float THORNS_MAX_BONUS = 2f;
    /** Safety margin taken off against a target with Thorns, in half-hearts; it never drops below zero. */
    public static final float THORNS_MARGIN_RELIEF = 1f;

    private SelfDamage() {
    }

    /** The Max self damage in force against a target with or without Thorns. Zero stays zero. */
    public static float maxSelf(float maxSelfDamage, boolean targetThorns) {
        return targetThorns && maxSelfDamage > 0 ? maxSelfDamage + THORNS_MAX_BONUS : maxSelfDamage;
    }

    /**
     * Refusal for a blast that would take {@code taken} health points from us at {@code hp + absorption} under
     * {@code rules}: VOID for an infinite or NaN value, COULD_KILL_YOU when Anti suicide is on and
     * {@code taken + margin >= health + absorption} (a totem in our hand doesn't relax it), SELF_DAMAGE when
     * {@code taken > Max self damage}, or NONE. Against a target with Thorns, Max self damage allows
     * {@link #THORNS_MAX_BONUS} more (only when the setting is above zero) and the Safety margin is
     * {@link #THORNS_MARGIN_RELIEF} smaller, never below zero, so a blast that could kill us is still refused.
     */
    public static Reject check(float taken, float hp, Rules rules, boolean targetThorns) {
        if (Float.isInfinite(taken) || Float.isNaN(taken)) return Reject.VOID;
        float max = maxSelf(rules.maxSelfDamage(), targetThorns);
        float margin = rules.safetyMargin();
        if (targetThorns) margin = Math.max(0, margin - THORNS_MARGIN_RELIEF);
        if (rules.antiSuicide() && taken + margin >= hp) return Reject.COULD_KILL_YOU;
        if (taken > max) return Reject.SELF_DAMAGE;
        return Reject.NONE;
    }
}
