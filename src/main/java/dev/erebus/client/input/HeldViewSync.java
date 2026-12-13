package dev.erebus.client.input;

/**
 * The speed of a held view's catch-up: a base turned at random for each hold, plus the player's own camera movement at
 * the time.
 *
 * <p>The base is never zero, so the catch-up does not rely on the player's hand to finish, and it is picked per hold so
 * no two catch-ups turn at the same fixed rate. The player's own movement is added in full, so a fast flick is matched
 * and the screen's view cannot get away from the player. The turn is clamped to the gap still open, so it can never
 * pass the view it is closing on.
 *
 * <p>Pure arithmetic, so the rules can be tested without a client.
 */
final class HeldViewSync {
    /** Slowest and fastest base for one catch-up, in degrees per second. */
    static final float BASE_MIN = 300f;
    static final float BASE_MAX = 540f;
    /** The most of the player's own speed that is added: a wild flick cannot make the catch-up spin. */
    static final double MANUAL_MAX = 2400;
    /** How long after the mouse stops the added speed takes to fade, in seconds. */
    static final double MANUAL_DECAY_SECONDS = 0.10;

    private HeldViewSync() {
    }

    /** A base turn rate for one catch-up, from a random roll in [0, 1). */
    static float baseSpeed(double roll) {
        double r = Double.isFinite(roll) ? Math.max(0, Math.min(1, roll)) : 0;
        return (float) (BASE_MIN + (BASE_MAX - BASE_MIN) * r);
    }

    /** The catch-up's top speed: the base, plus the player's own camera speed, in degrees per second. */
    static double turnSpeed(double base, double manual) {
        double b = Double.isFinite(base) ? Math.max(0, base) : 0;
        double m = Double.isFinite(manual) ? Math.max(0, Math.min(MANUAL_MAX, manual)) : 0;
        return b + m;
    }

    /** The player's own camera speed this frame, from their mouse counts and the frame time. */
    static double manualSpeed(double dx, double dy, double degreesPerCount, double dt) {
        if (!(dt > 0) || !Double.isFinite(degreesPerCount)) return 0;
        double d = Math.hypot(dx * degreesPerCount, dy * degreesPerCount) / dt;
        return Double.isFinite(d) ? Math.max(0, Math.min(MANUAL_MAX, d)) : 0;
    }

    /** How far a catch-up may turn this frame: never past the gap it is closing. */
    static double step(double gap, double speed, double dt) {
        if (!(gap > 0) || !(speed > 0) || !(dt > 0)) return 0;
        return Math.min(gap, speed * Math.min(dt, 0.1));
    }

    /**
     * The top speed for this frame, in degrees per second: the base plus the player's own speed, but never so fast that
     * one frame would pass the gap still open. This is the speed limit {@link HeldView} gives the catch-up's mouse turn.
     */
    static double topSpeed(double gap, double base, double manual, double dt) {
        double speed = turnSpeed(base, manual);
        return dt > 0 ? step(gap, speed, dt) / dt : speed;
    }
}
