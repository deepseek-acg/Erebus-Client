package dev.erebus.client.module.movement.elytra;

/**
 * The pitch that holds a height over the ground, as plain math. Meant to be called once a tick with the height still
 * to gain, the climb it already has and how fast it is going.
 *
 * <p>Pointing the nose straight at a point above is what makes an elytra fly into the ground: it climbs at full pitch,
 * spends every bit of speed getting there, then has none left to stay up and sinks nose-up. This holds a climb rate
 * instead, leads with the climb it already has so it settles onto the height instead of porpoising through it, and
 * never asks for more nose-up than the speed can pay for. When there is no speed to spend it glides level, which is
 * all an elytra can do without a rocket.
 *
 * <p>No Minecraft types, so it can be tested on its own and against the game's own glide equations.
 */
public final class AltitudeControl {
    /** The most climb it ever asks for, in blocks per second. */
    public static final double MAX_CLIMB = 12;
    /** The speed at which an elytra may start pointing up at all. */
    public static final double CLIMB_SPEED = 16;
    /** Below this much air under it, the nose is not pointed at the ground. */
    public static final double LOW_AIR = 12;

    /** Leftover height error, so the steady sink of a level glide doesn't leave it a few blocks low. */
    private double integral;

    /** Forgets the height it has been holding: a new route, or the start of a new glide. */
    public void reset() {
        integral = 0;
    }

    /**
     * @param dy                blocks still to gain (negative when too high)
     * @param climbPerSecond    the climb it has now, blocks per second
     * @param speedPerSecond    how fast it is going
     * @param maxPitch          the steepest the nose may be, up or down
     * @param heightAboveGround how much air is under it
     * @param trim              nose-down (+) or up (-) a little on top, degrees
     * @return the pitch to steer with in degrees, positive down
     */
    public double pitch(double dy, double climbPerSecond, double speedPerSecond, double maxPitch,
                        double heightAboveGround, double trim) {
        return pitch(dy, 0, climbPerSecond, speedPerSecond, maxPitch, heightAboveGround, trim);
    }

    /**
     * As {@link #pitch(double, double, double, double, double, double)}, but holding a climb rate of its own: a
     * descent along an approach slope is wanted before the height error has built up, or the flight arrives late and
     * has to dive for the last stretch.
     */
    public double pitch(double dy, double wantedClimb, double climbPerSecond, double speedPerSecond, double maxPitch,
                        double heightAboveGround, double trim) {
        if (!Double.isFinite(dy) || !Double.isFinite(wantedClimb) || !Double.isFinite(climbPerSecond)
                || !Double.isFinite(speedPerSecond) || !Double.isFinite(heightAboveGround)) {
            return 0; // a bad height never steers the nose
        }
        double limit = Math.abs(maxPitch);
        integral = clamp(integral + dy * 0.03, -5, 5);
        double want = clamp(dy * 0.7 + wantedClimb + integral - climbPerSecond * 0.9, -14, MAX_CLIMB);
        double angle = -Math.toDegrees(Math.asin(clamp(want / Math.max(15, speedPerSecond), -0.75, 0.75)));
        // nose-up is what costs speed, so it is the side that has to be paid for
        angle = clamp(angle, -Math.min(limit, climbLimit(speedPerSecond)), limit);
        if (heightAboveGround < LOW_AIR) angle = Math.min(angle, 6); // level out before the ground, whatever it wants
        return clamp(angle + trim, -limit, limit);
    }

    /**
     * The height to aim for as a route ends: the full clearance away from the end, easing down to two blocks right at
     * it, so the flight comes in on a glide slope instead of arriving high and diving at the endpoint.
     *
     * @param clearance how high over the ground it flies
     * @param groundY   the ground height at the end
     * @param toEnd     horizontal blocks still to the end (along the route)
     */
    public static double approachHeight(double clearance, double groundY, double toEnd) {
        double approach = approachStart(clearance);
        if (toEnd >= approach) return groundY + clearance;
        return groundY + 2 + (clearance - 2) * Math.max(0, toEnd) / approach;
    }

    /** How far from the end the approach slope begins, in blocks. */
    public static double approachStart(double clearance) {
        // an elytra sinks about three blocks a second even level (at about 30 m/s: LivingEntity.updateFallFlyingMovement
        // at pitch 0), so a gentle slope is all it can follow without arriving high and having to dive for the last
        // stretch
        return Math.max(32, clearance * 8);
    }

    /** The descent rate the approach slope wants at this speed, blocks per second (negative). */
    public static double approachClimb(double clearance, double speedPerSecond) {
        return -(Math.max(0, clearance - 2) / approachStart(clearance)) * speedPerSecond;
    }

    /** The steepest nose-up worth asking for at this speed: an elytra that climbs harder stalls. */
    public static double climbLimit(double speedPerSecond) {
        return clamp(speedPerSecond - CLIMB_SPEED, 0, 22);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
