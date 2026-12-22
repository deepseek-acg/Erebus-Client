package dev.erebus.client.module.player;

/** The rules behind Auto Tool, with no game state in them. */
public final class ToolRules {
    private ToolRules() {
    }

    /**
     * The slot that finishes the block soonest, or -1 to stay on the one in hand: another only wins when it is faster
     * from here on. A swap starts the block over, so {@code done} (0..1), the share already mined, counts for the held
     * one only. Of equally fast slots the first is taken.
     *
     * @param ticks what each slot needs for the whole block; {@link Integer#MAX_VALUE} for one not to use
     */
    public static int pick(int[] ticks, int held, double done) {
        double left = held < 0 || ticks[held] == Integer.MAX_VALUE ? Integer.MAX_VALUE
                : Math.max(1, Math.ceil(ticks[held] * (1 - done) - 1.0E-6));
        int best = -1;
        for (int i = 0; i < ticks.length; i++) {
            if (i == held || ticks[i] >= left) continue;
            if (best < 0 || ticks[i] < ticks[best]) best = i;
        }
        return best;
    }

    /** A wait picked at random between {@code low} and {@code high}, for a draw {@code u} in 0..1. */
    public static long delay(double low, double high, double u) {
        return Math.round(low + (high - low) * u);
    }

    /** Whether a tool is so worn that Save tools leaves it alone. */
    public static boolean worn(int maxDamage, int damage, int keep) {
        return maxDamage > 0 && maxDamage - damage <= keep;
    }
}
