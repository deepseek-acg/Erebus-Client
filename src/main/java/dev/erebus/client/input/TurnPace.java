package dev.erebus.client.input;

/**
 * How fast a turn has to be. A turn that always goes as fast as it may snaps the camera round even when what it is for
 * is several ticks away; one paced here uses the time there is. Pure arithmetic over the law {@link MouseSim} moves a
 * prompt turn by: each moment it closes {@code ease} of the gap a second, no slower than {@code min} and no faster than
 * {@code max} degrees a second.
 */
public final class TurnPace {
    private TurnPace() {
    }

    /** Seconds until a turn of {@code angle} degrees has {@code tol} left to go. */
    public static double seconds(double angle, double tol, double ease, double min, double max) {
        double gap = angle, time = 0;
        if (gap <= tol) return 0;
        // at the top speed until the ease asks for less
        double eased = Math.max(tol, max / ease);
        if (gap > eased) {
            time += (gap - eased) / max;
            gap = eased;
        }
        // easing until that would be slower than the slow end
        double slow = Math.max(tol, Math.min(min, max) / ease);
        if (gap > slow) {
            time += Math.log(gap / slow) / ease;
            gap = slow;
        }
        return gap > tol ? time + (gap - tol) / Math.min(min, max) : time;
    }

    /**
     * The lowest top speed between {@code min} and {@code max} that has the turn within {@code tol} of its target
     * after {@code seconds}: {@code max} when none is fast enough.
     */
    public static double topSpeed(double angle, double tol, double seconds, double ease, double min, double max) {
        if (seconds(angle, tol, ease, min, max) >= seconds) return max;
        if (seconds(angle, tol, ease, min, min) <= seconds) return min;
        double low = min, high = max;
        for (int i = 0; i < 24; i++) {
            double mid = (low + high) / 2;
            if (seconds(angle, tol, ease, min, mid) <= seconds) high = mid;
            else low = mid;
        }
        return high;
    }

    /** The turn that goes at just the speed a module is set to, degrees. */
    public static final double USUAL = 45;
    /** The fastest a wide turn is sped up to, degrees a second; a module set faster than this keeps its own speed. */
    public static final double FASTEST = 1200;
    /** How a hand's top speed grows with the width of its turn: speed = width to this power. */
    private static final double GROWTH = 0.7;

    /**
     * The top speed for a turn of {@code degrees}, for a module set to {@code low}..{@code high}. A person's hand goes
     * faster the further it has to go: over 1,700 turns of someone crystalling by hand, the peak was about 400 degrees
     * a second for 30 degrees, 600 for 75 and 900 past 90, so a turn four times as wide took only twice as long. At
     * one speed for all, a wide turn crawls next to a small one.
     */
    public static double sized(double degrees, double low, double high) {
        double speed = high * Math.pow(Math.max(0, degrees) / USUAL, GROWTH);
        return Math.clamp(speed, Math.min(low, high), Math.max(high, FASTEST));
    }
}
