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
}
