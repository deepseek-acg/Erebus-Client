package dev.erebus.client.input;

/**
 * The sideways shape of a turn: where its bow turns hardest and how it fades at both ends.
 *
 * <p>A hand rarely pulls straight. A flick starts along the line, bends most at some point inside the turn and
 * straightens again as it lands. The old shape bent hardest on the first frame and then only decayed. Here the bend is
 * a smooth bump that peaks at {@code curvePeak} (the share of the turn where the strongest bend falls, measured from
 * the player's turns as {@link CameraProfile#bendAtP50()}), is zero at both ends, and never stronger than the
 * profile's curve. The path's widest sideways point falls later than the bend's peak, as it does in the recording.
 *
 * <p>The step length stays the module's own; only its direction turns. The bump's fifth power keeps its average bend
 * below the old shape's, so it arrives in the same or fewer frames at every rate from 15 to 240 fps (checked by
 * {@code TurnShapeTest} across turn sizes, eases, curves and speed limits). That is why the peak is capped at
 * {@link #MAX_CURVE_PEAK}: a later, wider bend uses more of the step and can add a frame at low frame rates.
 */
public final class TurnShape {
    /** Where a hand's bow usually turns hardest when there is no recording: a little before halfway. */
    public static final float DEFAULT_CURVE_PEAK = 0.36f;
    /** Bounds for a learned peak, so a single odd turn cannot put the bow on the first or last frame. */
    static final float MIN_CURVE_PEAK = 0.25f;
    static final float MAX_CURVE_PEAK = 0.36f;

    private TurnShape() {
    }

    /**
     * The sideways bend factor for a turn at {@code progress} (0 at the start, 1 at the target), for {@code curve}
     * and {@code sign} (-1 or 1), with the bow turning hardest at {@code curvePeak}. The bend is zero at both ends and
     * at most {@code curve} in size, so the view turns no wider than the profile's own curve did.
     */
    public static double bend(double progress, double curve, double sign, double peak) {
        return bendAt(progress, curve, sign, clamp(peak, MIN_CURVE_PEAK, MAX_CURVE_PEAK));
    }

    /**
     * The same bump at an explicit peak between 0.05 and 0.95, without the recorded-peak bounds: the hand layer's late
     * counter-bend turns the other way near the end of the turn, far past the main bow. Zero at both ends; 1 at
     * {@code peak}.
     */
    static double bendAt(double progress, double curve, double sign, double peak) {
        if (curve <= 0 || progress <= 0 || progress >= 1) return 0;
        double c = clamp(peak, 0.05, 0.95);
        double b = (1 - c) / c; // the bump's mode is 1 / (1 + b) = c, with finite slopes at both ends
        double top = c * Math.pow(1 - c, b);
        double worth = (progress * Math.pow(1 - progress, b)) / top;
        // fifth power: same peak, lower average bend, so sharing the step with the bow never slows the turn
        double worth2 = worth * worth;
        return curve * sign * worth2 * worth2 * worth;
    }

    /** {@link #bend(double, double, double, double)} with the default peak. */
    public static double bend(double progress, double curve, double sign) {
        return bend(progress, curve, sign, DEFAULT_CURVE_PEAK);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
