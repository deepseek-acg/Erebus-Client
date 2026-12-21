package dev.erebus.client.module.combat.clicker;

/**
 * The pure rules behind Auto Clicker's Realistic mode, free of game state so they can be tested: the drop a long hold
 * adds to the click speed, the random slow or fast periods laid on top of the normal rhythm, and how far either may
 * move the speed.
 */
public final class ClickerRealism {
    /** The slowest speed Realistic mode can pull the rhythm down to, in CPS. */
    public static final double MIN_CPS = 1.0;

    private ClickerRealism() {
    }

    /** A rolled slow or fast period. {@code factor} is the share added to the speed target (negative slows it down). */
    public record Phase(double factor, double lengthSeconds, double gapSeconds) {
    }

    /**
     * How many CPS a continuous hold has lost after {@code heldSeconds} seconds: 0 until {@code driftAfter} seconds
     * have passed, then {@code driftRate} CPS for every further second, up to {@code maxDrift}. A rate or cap of 0
     * turns the drift off.
     */
    public static double fatigueCps(double heldSeconds, double driftAfter, double driftRate, double maxDrift) {
        if (!(heldSeconds > driftAfter) || !(driftRate > 0) || !(maxDrift > 0)) return 0;
        return Math.min(maxDrift, (heldSeconds - driftAfter) * driftRate);
    }

    /** The speed a click gap runs at: {@code cps} less the fatigue drop, never below {@link #MIN_CPS}. */
    public static double speed(double cps, double fatigueCps) {
        if (!(cps > 0)) return MIN_CPS;
        double drop = fatigueCps > 0 ? fatigueCps : 0;
        return Math.max(MIN_CPS, cps - drop);
    }

    /**
     * The target speed a period pulls toward: {@code target} moved by {@code factor} (negative slows, positive speeds
     * up), kept between {@link #MIN_CPS} and the set high end {@code highCps} so a fast period never beats the CPS
     * range the player chose.
     */
    public static double phaseTarget(double target, double factor, double highCps) {
        if (!(target > 0)) return MIN_CPS;
        double move = Double.isFinite(factor) ? factor : 0;
        double moved = target * (1 + move);
        double top = Math.max(MIN_CPS, highCps);
        return Math.max(MIN_CPS, Math.min(top, moved));
    }

    /**
     * Rolls one slow or fast period. {@code fastChance}, {@code phaseAmount} and the rolls are shares from 0 to 1.
     * A period slows down unless {@code rollKind} falls under {@code fastChance}; its size is half to all of
     * {@code phaseAmount}, its length 0.75 to 1.25 times {@code phaseLength}, and the wait after it 0.5 to 1.5 times
     * {@code phaseEvery}.
     */
    public static Phase pickPhase(double phaseEvery, double phaseLength, double phaseAmount, double fastChance,
                                  double rollKind, double rollSize, double rollLength, double rollGap) {
        boolean fast = rollKind < clamp01(fastChance);
        double size = nonNegative(phaseAmount) * (0.5 + 0.5 * clamp01(rollSize));
        double length = nonNegative(phaseLength) * (0.75 + 0.5 * clamp01(rollLength));
        double gap = nonNegative(phaseEvery) * (0.5 + clamp01(rollGap));
        return new Phase(fast ? size : -size, length, gap);
    }

    private static double clamp01(double v) {
        return v > 0 ? Math.min(v, 1) : 0;
    }

    private static double nonNegative(double v) {
        return v > 0 ? v : 0;
    }
}
