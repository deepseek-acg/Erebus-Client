package dev.erebus.arena;

import java.util.Locale;

/** Counts what choosing pearls takes a fighter in one match, for one line in the log that is easy to search for. */
public final class PearlCount {
    private int ticks, asked, begun, thrown;
    private long nanos, askedNanos, worst;

    /**
     * One tick of the fight.
     *
     * @param asked whether it was worked out if and where to throw, and not clear beforehand
     * @param took  the time it needed either way, in nanoseconds
     */
    public void tick(boolean asked, long took) {
        ticks++;
        nanos += took;
        worst = Math.max(worst, took);
        if (!asked) return;
        this.asked++;
        askedNanos += took;
    }

    /** A throw has begun: the hands are taken and the camera turns. */
    public void begun() {
        begun++;
    }

    /** It was clicked. */
    public void thrown() {
        thrown++;
    }

    /** The whole match; what each number means is in {@code tools/arena/README.md}. */
    public String line(int match, String fighter) {
        return String.format(Locale.ROOT, "pearls match=%d fighter=%s ticks=%d asked=%.1f%% begun=%d thrown=%d "
                        + "avgms=%.3f askedms=%.3f worstms=%.3f", match, fighter, ticks,
                ticks == 0 ? 0 : 100.0 * asked / ticks, begun, thrown, ms(nanos, ticks), ms(askedNanos, asked),
                ms(worst, 1));
    }

    private static double ms(long nanos, int ticks) {
        return ticks == 0 ? 0 : nanos / 1e6 / ticks;
    }
}
