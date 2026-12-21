package dev.erebus.client.input;

/**
 * How much of a module's synthetic camera turn gives way to the player's own mouse, and how calm the hand's
 * synthetic noise becomes while the player is moving. Pure, so every curve here is testable without a client.
 *
 * <p>Yielding is immediate and complete: any frame where the player's mouse movement is not mostly towards the
 * turn's goal (against it, sideways or across it) takes the camera for that frame, so the module adds nothing and
 * cannot fight the player's hand. Only movement mostly towards the goal lets the module add its step. The yield
 * fades smoothly after the player stops, so the aura does not snap back and the camera never alternates between two
 * directions frame to frame. Calm rises at once while the player's mouse is moving, suppressing the synthetic pulse,
 * tremor and sway that would otherwise show as jitter against their hand.
 */
public final class SteerBlend {
    /** Largest share of the module's step that yields to the player's own mouse: the whole step. */
    public static final double MAX_YIELD = 1.0;
    /** Time for the yield to fade after the player stops pushing, seconds. */
    public static final double RELEASE_SECONDS = 0.20;
    /** Time for the calm to fade after the player stops moving their mouse, seconds. */
    public static final double CALM_SECONDS = 0.15;
    /** The player's own movement of this many mouse counts in one frame counts as fully moving. */
    public static final double BUSY_COUNTS = 1.0;
    /**
     * How much of the player's movement must point along the turn's goal to count as helping it: the cosine of the
     * angle between them is at least this, so only movement within 60 degrees of the goal helps; sideways movement
     * and anything further off take the camera. A pure geometric threshold, so the test can pin it.
     */
    public static final double HELPING_DOT = 0.5;

    /**
     * The two envelopes carried from frame to frame.
     *
     * @param yield how much of the module's step gives way, 0..{@link #MAX_YIELD}
     * @param calm  how much the player's own mouse movement is present, 0..1, for calming synthetic noise
     */
    public record State(double yield, double calm) {
        public static final State NONE = new State(0, 0);
    }

    private SteerBlend() {
    }

    /**
     * The player's own movement this frame that is not mostly towards the turn, in degrees: 0 when the movement
     * helps the turn (is within 60 degrees of its direction), otherwise its full length. Any non-helping movement
     * takes the frame from the module, so it cannot carry the camera past where the player is steering it.
     *
     * @param userYaw    player yaw movement this frame, degrees
     * @param userPitch  player pitch movement this frame, degrees
     * @param towardYaw  unit yaw direction of the turn
     * @param towardPitch unit pitch direction of the turn
     * @return 0 for movement mostly towards the goal, otherwise the movement's length in degrees
     */
    public static double opposeDegrees(double userYaw, double userPitch, double towardYaw, double towardPitch) {
        double len = Math.hypot(userYaw, userPitch);
        if (len <= 1e-12) return 0;
        double along = (userYaw * towardYaw + userPitch * towardPitch) / len;
        return along >= HELPING_DOT ? 0 : len;
    }

    /**
     * Advances the yield and calm envelopes by one frame.
     *
     * @param previous    the state from the last frame, or null for none
     * @param opposeDeg   player movement not helping the turn this frame, degrees (0 when moving mostly towards it)
     * @param userMoveDeg the player's own angular movement this frame, degrees
     * @param perCount    degrees the camera turns for one mouse count
     * @param dt          frame time, seconds
     * @return the next state; both parts are at least this frame's draw and only decay when the player stops
     */
    public static State step(State previous, double opposeDeg, double userMoveDeg, double perCount, double dt) {
        State prev = previous == null ? State.NONE : previous;
        // any non-helping movement takes the whole frame: the player's hand always wins while it moves
        double instantYield = opposeDeg > 0 ? MAX_YIELD : 0;
        double instantCalm = perCount <= 0 ? 0 : clamp(userMoveDeg / (perCount * BUSY_COUNTS), 0, 1);
        double yield, calm;
        if (dt > 0) {
            yield = Math.max(instantYield, prev.yield() * Math.exp(-dt / RELEASE_SECONDS));
            calm = Math.max(instantCalm, prev.calm() * Math.exp(-dt / CALM_SECONDS));
        } else {
            // no time passed: keep the old envelopes rather than letting them decay on a duplicate frame
            yield = Math.max(instantYield, prev.yield());
            calm = Math.max(instantCalm, prev.calm());
        }
        return new State(clamp(yield, 0, MAX_YIELD), clamp(calm, 0, 1));
    }

    /**
     * The envelopes for a frame where the player's own movement reached or crossed the target, so no synthetic step
     * goes out: yield from an earlier push ends at once (the next frame measures opposition fresh), while calm still
     * follows the player's hand.
     */
    public static State resetYield(State previous, double userMoveDeg, double perCount, double dt) {
        State prev = previous == null ? State.NONE : previous;
        return step(new State(0, prev.calm()), 0, userMoveDeg, perCount, dt);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
