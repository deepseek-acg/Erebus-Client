package dev.erebus.client.module.movement.elytra;

/**
 * The aim a flight turns to, eased towards where the plan wants it instead of being snapped there every tick: a
 * first-order lag of {@code tau} seconds. A heading that moves a little at a time (a route point going by, the height
 * control correcting) therefore becomes one continuous turn, not a series of small corrections. Turns the short way
 * round the ±180° seam.
 *
 * <p>No Minecraft types, so it can be tested on its own.
 */
public final class SmoothAim {
    private double yaw;
    private double pitch;
    private boolean started;

    /** Forgets the aim: the next flight begins from wherever the player is looking then. */
    public void reset() {
        started = false;
        yaw = 0;
        pitch = 0;
    }

    public boolean started() {
        return started;
    }

    /** Begins at a view (the player's, when a flight starts) instead of snapping to the first target. */
    public void start(float yaw, float pitch) {
        this.yaw = wrap(yaw);
        this.pitch = clampPitch(pitch);
        started = true;
    }

    /**
     * Moves the aim towards the target. The same fraction of the gap is closed per second whatever the tick length,
     * so a server running slower changes how far each tick moves, not how long the turn takes.
     *
     * @param tau how long the aim takes to close about two thirds of a gap, seconds
     * @param dt  time since the last step, seconds
     */
    public void step(float targetYaw, float targetPitch, double tau, double dt) {
        float ty = (float) wrap(targetYaw);
        float tp = clampPitch(targetPitch);
        if (!started) {
            start(ty, tp);
            return;
        }
        if (!(dt > 0) || !Double.isFinite(dt)) return; // no time passed: nothing to move
        if (!(tau > 0) || !Double.isFinite(tau)) {
            start(ty, tp); // no smoothing asked for: go straight there
            return;
        }
        double a = 1 - Math.exp(-dt / tau);
        yaw = wrap(yaw + wrap(ty - yaw) * a);
        pitch = clampPitch((float) (pitch + (tp - pitch) * a));
    }

    public float yaw() {
        return (float) yaw;
    }

    public float pitch() {
        return (float) pitch;
    }

    private static double wrap(double degrees) {
        double d = degrees % 360.0;
        if (d >= 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }

    private static float clampPitch(float pitch) {
        return Math.max(-90f, Math.min(90f, pitch));
    }
}
