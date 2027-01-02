package dev.erebus.arena;

import dev.erebus.client.bot.Step;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Counts what a fighter's feet do in one match, tick by tick, for one line in the log that is easy to search for. */
public final class FeetCount {
    private static final double TICKS_A_SECOND = 20;

    private int ticks, chosen, forward, inReach, keptOff, turns;
    private long nanos, worst;
    private @Nullable Step before;

    /**
     * One tick of the fight.
     *
     * @param step    the step chosen, or null while the feet don't hold the keys
     * @param inReach whether the opponent could hit us with a sword from where they are
     * @param keptOff whether somebody else had the walking keys
     * @param took    the time the feet needed, in nanoseconds
     */
    public void tick(@Nullable Step step, boolean inReach, boolean keptOff, long took) {
        ticks++;
        if (inReach) this.inReach++;
        if (keptOff) this.keptOff++;
        worst = Math.max(worst, took);
        if (step != null) {
            chosen++;
            nanos += took;
            if (step.forward() > 0) forward++;
            // after a gap there is no tick before, and whatever was held then is no turn
            if (before != null && (step.forward() != before.forward() || step.left() != before.left())) turns++;
        }
        before = step;
    }

    /** How often forward or left changed from one tick to the next, for each second with a step chosen. */
    double turnsPerSecond() {
        return chosen == 0 ? 0 : turns * TICKS_A_SECOND / chosen;
    }

    /** What choosing a step takes. Ticks without one cost next to nothing and would only make it look cheaper. */
    double averageMs() {
        return chosen == 0 ? 0 : nanos / 1e6 / chosen;
    }

    /** The whole match; what each number means is in {@code tools/arena/README.md}. */
    public String line(int match, String fighter) {
        return String.format(Locale.ROOT, "feet match=%d fighter=%s ticks=%d chosen=%.1f%% forward=%.1f%% reach=%.1f%% "
                        + "keptoff=%.1f%% turns=%.2f avgms=%.3f worstms=%.3f", match, fighter, ticks, percent(chosen),
                percent(forward), percent(inReach), percent(keptOff), turnsPerSecond(), averageMs(), worst / 1e6);
    }

    private double percent(int of) {
        return ticks == 0 ? 0 : 100.0 * of / ticks;
    }
}
