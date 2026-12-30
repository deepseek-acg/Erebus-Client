package dev.erebus.client.input;

import dev.erebus.client.notify.Notifications;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Makes sure no module keeps the camera from the player for long. A module that turns the camera may hold the player's
 * own mouse off meanwhile ({@link MouseSim#aim}), and asks for that again every tick. Each has a time limit of its own,
 * but some are many seconds long, and a module that fails to reach its end would keep asking: to the player the camera
 * is simply frozen.
 *
 * <p>So the time the player spends moving their mouse against a held camera is counted here, at the one place every
 * turn goes through. Past {@link #LIMIT_NANOS} the camera is theirs, no module turns it for {@link #REST_NANOS}, and
 * the log and a notification say which one it was. A hand that rests costs nothing: a turn nobody is fighting is left to
 * finish.
 */
public final class CameraGuard {
    private static final Logger LOG = LoggerFactory.getLogger("erebus");

    /** Longest the player may be moving the mouse without the camera following: longer than any single turn takes. */
    static final long LIMIT_NANOS = 2_000_000_000L;
    /** How long modules leave the camera alone after that. */
    static final long REST_NANOS = 1_500_000_000L;
    /** Less movement than this in all is a hand resting on the mouse, in degrees. */
    static final double MIN_DEGREES = 20;
    /** A hand still for longer than this is not moving: mice don't report every frame. */
    private static final long STILL_NANOS = 100_000_000L;

    private static final CameraGuard GUARD = new CameraGuard();

    private long lastFrame;
    private long lastMove;
    private long fought;
    private double degrees;
    private long restUntil;
    private boolean resting;

    CameraGuard() {
    }

    /**
     * One frame: whether the camera has to be given back now.
     *
     * @param held whether the player's movement is being thrown away
     * @param hand how far their hand moved this frame, in degrees
     */
    boolean frame(long now, boolean held, double hand) {
        long dt = Math.min(now - lastFrame, STILL_NANOS);
        lastFrame = now;
        if (!held) {
            fought = 0;
            degrees = 0;
            return false;
        }
        if (hand > 0) lastMove = now;
        if (now - lastMove > STILL_NANOS) return false;
        fought += dt;
        degrees += hand;
        if (fought < LIMIT_NANOS || degrees < MIN_DEGREES) return false;
        fought = 0;
        degrees = 0;
        restUntil = now + REST_NANOS;
        resting = true;
        return true;
    }

    /** Whether modules have to leave the camera alone at {@code now}. */
    boolean restingAt(long now) {
        if (resting && now - restUntil >= 0) resting = false;
        return resting;
    }

    /** Called by the mouse handler every frame in game, with the player's own counts. Ends a turn held too long. */
    public static void watch(double dx, double dy) {
        // Auto Burrow holds every key along with the mouse and has its own, shorter end: half a burrow is worse
        boolean held = MouseSim.holdingCamera() && !InputFreeze.active();
        if (!GUARD.frame(System.nanoTime(), held, Math.hypot(dx, dy) * MouseSim.degreesPerCount())) return;
        String who = InputLock.holderName() == null ? "a module" : InputLock.holderName();
        LOG.warn("Camera given back: {} had held it for {} s of mouse movement", who, LIMIT_NANOS / 1_000_000_000L);
        Notifications.push("Camera", who + " held your camera too long, so it was given back",
                Notifications.Kind.WARNING);
        MouseSim.stop();
    }

    /** Whether the camera was just given back and no module may turn it yet. */
    public static boolean resting() {
        return GUARD.restingAt(System.nanoTime());
    }
}
