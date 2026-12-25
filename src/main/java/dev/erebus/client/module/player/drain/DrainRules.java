package dev.erebus.client.module.player.drain;

/** Which liquid Auto Drain goes for, kept apart from the game so it can be tested. */
public final class DrainRules {
    private DrainRules() {
    }

    /**
     * Whether a source counts as new: it wasn't one the tick before, at a place that was looked at then. A place that
     * only just came into view (you walked up to a lake) was there all along, and isn't.
     */
    public static boolean appeared(boolean seenBefore, boolean wasSource, boolean isSource) {
        return isSource && seenBefore && !wasSource;
    }

    /**
     * Whether water put back in a source grows back at once: with two water sources beside it and something to stand on
     * underneath, the game turns it into a source again ({@code FlowingFluid.canConvertToSource}). Scooping it is
     * no use, and a source it grew itself is no newcomer either.
     */
    public static boolean regrows(boolean water, int sourcesBeside, boolean heldBelow) {
        return water && sourcesBeside >= 2 && heldBelow;
    }

    /**
     * Whether you emptied a bucket of this liquid yourself just now: one fewer full bucket and one more empty one than
     * the tick before. Another module's bucket counts too, as it is yours as well.
     */
    public static boolean emptied(int fullBefore, int fullNow, int emptyBefore, int emptyNow) {
        return fullNow < fullBefore && emptyNow > emptyBefore;
    }

    /** Whether a roll in [0, 1) passes a chance given in percent. */
    public static boolean passes(double roll, double percent) {
        return roll * 100 < percent;
    }
}
