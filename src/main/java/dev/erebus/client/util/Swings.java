package dev.erebus.client.util;

import net.minecraft.world.entity.LivingEntity;

/**
 * How far into its arm swing an entity is. 26.4 keeps the swing in a {@code SwingState} and no longer has the
 * {@code swinging}/{@code swingTime} fields; these read the same numbers back from the swing's animation.
 */
public final class Swings {
    private Swings() {
    }

    /** Ticks since the entity's current swing started, or {@link Integer#MAX_VALUE} when it is not swinging. */
    public static int ticks(LivingEntity e) {
        LivingEntity.SwingDescription d = e.getCurrentSwing();
        if (d == null) return Integer.MAX_VALUE;
        if (d.durationTicks() <= 0) return 0;
        return Math.min(d.durationTicks(), Math.round(e.getSwingAnimation(0f) * d.durationTicks()));
    }

    /** Whether the entity is swinging and its swing started at most {@code maxTicks} ago. */
    public static boolean justStarted(LivingEntity e, int maxTicks) {
        return e.getCurrentSwing() != null && ticks(e) <= maxTicks;
    }
}
