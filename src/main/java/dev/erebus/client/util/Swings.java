package dev.erebus.client.util;

import dev.erebus.client.mixin.LivingEntityAccess;
import dev.erebus.client.mixin.SwingStateAccess;
import net.minecraft.world.entity.LivingEntity;

/**
 * How far into its arm swing an entity is. 26.4 keeps the swing in a {@code SwingState}, whose tick count runs one ahead
 * of the old {@code swingTime}: it is 0 only until the entity's next tick.
 */
public final class Swings {
    private Swings() {
    }

    /**
     * Ticks since the entity's current swing started: 0 on its first tick, -1 before that, and
     * {@link Integer#MAX_VALUE} when it is not swinging.
     */
    public static int ticks(LivingEntity e) {
        if (e.getCurrentSwing() == null) return Integer.MAX_VALUE;
        return ((SwingStateAccess) ((LivingEntityAccess) e).erebus$swingState()).erebus$ticks() - 1;
    }

    /** Whether the entity is swinging and its swing started at most {@code maxTicks} ago. */
    public static boolean justStarted(LivingEntity e, int maxTicks) {
        return ticks(e) <= maxTicks;
    }
}
