package dev.erebus.client.module.combat.legacy;

/** Whether a sprint jump works against a knockback, free of game state so it can be tested. */
public final class KnockPlan {
    /** The jump has to push within 60 degrees of straight against the knockback. */
    private static final double AGAINST = 0.5;

    private KnockPlan() {
    }

    /** Whether you face into the knockback: a sprint jump pushes you the way you look (all horizontal components). */
    public static boolean facingInto(double lookX, double lookZ, double knockX, double knockZ) {
        double look = Math.hypot(lookX, lookZ), knock = Math.hypot(knockX, knockZ);
        if (look < 1e-6 || knock < 1e-6) return false;
        return -(lookX * knockX + lookZ * knockZ) / (look * knock) >= AGAINST;
    }
}
