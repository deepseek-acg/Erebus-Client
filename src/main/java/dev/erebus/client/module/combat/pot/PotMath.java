package dev.erebus.client.module.combat.pot;

/**
 * The numbers behind Auto Pot, free of game state so they can be tested: how much a splash of Instant Health heals,
 * how many potions bring you back to a given health, when a buff is due again, and the Gaussian timing every delay
 * is drawn from.
 *
 * <p>Vanilla facts (1.21.11): a splash affects every living entity whose hitbox (grown by the projectile margin) is
 * within 4 blocks of where the potion broke, scaled by {@code proximity = 1 - distance / 4}: a potion that breaks on
 * your own hitbox or at your feet has proximity 1 (MC ThrownSplashPotion.onHitAsPotion). Instant Health heals
 * {@code (int) (proximity * (4 << amplifier) + 0.5)} health, so 4 for Healing and 8 for Healing II
 * (MC HealOrHarmMobEffect.applyInstantenousEffect); timed effects get their duration scaled the same way.
 */
public final class PotMath {
    private PotMath() {
    }

    /** Proximity factor of a splash that broke {@code distance} blocks from your hitbox (0 at 4 blocks or more). */
    public static double proximity(double distance) {
        return Math.max(0, Math.min(1, 1 - distance / 4.0));
    }

    /** Health one splash of Instant Health at {@code amplifier} (0 = Healing, 1 = Healing II) gives at a proximity. */
    public static int heal(int amplifier, double proximity) {
        return (int) (proximity * (4 << Math.max(0, Math.min(amplifier, 28))) + 0.5);
    }

    /**
     * How many potions, each healing {@code each}, bring {@code health} up to {@code target}: at least one (a potion is
     * only planned when health is low), at most {@code max}.
     */
    public static int potionsToReach(double health, double target, int each, int max) {
        if (max <= 0) return 0;
        if (each <= 0) return 1;
        int n = (int) Math.ceil((target - health) / each);
        return Math.max(1, Math.min(max, n));
    }

    /**
     * Whether a buff with {@code remainingTicks} left is due again, refreshing {@code refreshSeconds} before it runs
     * out. A missing effect ({@code remainingTicks < 0}) is due; an infinite one (a beacon's, say) never is.
     */
    public static boolean due(int remainingTicks, boolean infinite, double refreshSeconds) {
        if (infinite) return false;
        if (remainingTicks < 0) return true;
        return remainingTicks <= refreshSeconds * 20.0;
    }

    /**
     * A Gaussian draw inside {@code [lo, hi]} from a standard normal {@code z}: centred on the middle, with a standard
     * deviation of a quarter of the width (so about 95% of draws land inside before clamping), clamped to the ends.
     * Most draws sit near the middle and the ends are rare, the way a person's timing spreads.
     */
    public static double gaussianIn(double lo, double hi, double z) {
        double a = Math.min(lo, hi), b = Math.max(lo, hi);
        double v = (a + b) / 2 + z * (b - a) / 4;
        return Math.max(a, Math.min(b, v));
    }

    /**
     * A time in milliseconds as whole game ticks (50 ms), rounded up or down at random in proportion to the remainder
     * ({@code u} uniform in [0, 1)): 75 ms is one tick half the time and two the other half, 1.5 on average.
     */
    public static int ticks(double ms, double u) {
        double t = Math.max(0, ms) / 50.0;
        int whole = (int) Math.floor(t);
        return u < t - whole ? whole + 1 : whole;
    }

    /** Whether the view is far enough down to throw: pitch (degrees, 90 = straight down) at least {@code from}. */
    public static boolean lowEnough(float pitch, float from) {
        return pitch >= from - 1e-3f;
    }
}
