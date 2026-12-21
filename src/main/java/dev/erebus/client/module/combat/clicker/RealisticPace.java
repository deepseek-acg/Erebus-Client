package dev.erebus.client.module.combat.clicker;

import java.util.random.RandomGenerator;

/**
 * Realistic mode's pace over time, pure so it can be tested: a hold that tires after a delay, and random slow or fast
 * periods that start, last and end on a steady clock. Times are in nanoseconds on any steady clock.
 */
public final class RealisticPace {
    /**
     * The tunables for one step, read from the settings before each gap. {@code driftAfter}, {@code phaseEvery} and
     * {@code phaseLength} are seconds, {@code driftRate} and {@code maxDrift} are CPS, and {@code phaseAmount} and
     * {@code fastChance} are shares from 0 to 1.
     */
    public record Config(double driftAfter, double driftRate, double maxDrift, double phaseEvery, double phaseLength,
                         double phaseAmount, double fastChance) {
    }

    private long holdStart;
    private long phaseEnd;
    private long nextPhase;
    private double phaseFactor;

    /** Forgets the hold and its period: the next call starts a new hold. */
    public void reset() {
        holdStart = 0;
        phaseEnd = 0;
        nextPhase = 0;
        phaseFactor = 0;
    }

    /**
     * Advances the hold and its slow or fast period to {@code now} and returns the target speed: {@code baseTarget}
     * moved by the running period (none between periods). The first period starts one Phase frequency after the hold
     * began; each later one starts a rolled gap after the one before it ended. A hold starts on the first call after
     * construction or {@link #reset}.
     */
    public double target(long now, double baseTarget, double highCps, Config c, RandomGenerator r) {
        if (holdStart == 0) {
            holdStart = now;
            nextPhase = now + (long) (c.phaseEvery() * 1e9);
        }
        if (phaseEnd != 0 && now >= phaseEnd) {
            phaseEnd = 0;
            phaseFactor = 0;
        }
        if (nextPhase != 0 && now >= nextPhase) {
            ClickerRealism.Phase p = ClickerRealism.pickPhase(c.phaseEvery(), c.phaseLength(), c.phaseAmount(),
                    c.fastChance(), r.nextDouble(), r.nextDouble(), r.nextDouble(), r.nextDouble());
            phaseFactor = p.factor();
            phaseEnd = now + (long) (p.lengthSeconds() * 1e9);
            nextPhase = phaseEnd + (long) (p.gapSeconds() * 1e9);
        }
        return ClickerRealism.phaseTarget(baseTarget, phaseFactor, highCps);
    }

    /** The CPS the current hold has lost at {@code now}: 0 before a hold starts or while it is within its delay. */
    public double fatigueCps(long now, Config c) {
        if (holdStart == 0) return 0;
        return ClickerRealism.fatigueCps((now - holdStart) * 1e-9, c.driftAfter(), c.driftRate(), c.maxDrift());
    }
}
