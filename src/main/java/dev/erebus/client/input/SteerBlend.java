package dev.erebus.client.input;

/**
 * How calm a turn's synthetic hand noise becomes while the player moves their own mouse. The pulse, tremor and sway
 * ({@link HandTurn}) make a turn look like a hand; on top of a real hand they only show as jitter, so they quiet down
 * at once when the player's mouse moves and come back smoothly after it stops.
 *
 * <p>It never touches how far the turn moves: a module's turn goes on at its full step whatever the player's mouse
 * does. How much of the player's own movement counts is the caller's choice ({@link MouseSim#handShare}). Pure, so the
 * curve can be tested without a client.
 */
final class SteerBlend {
    /** Time for the calm to fade after the player stops moving their mouse, seconds. */
    static final double CALM_SECONDS = 0.15;
    /** The player's own movement of this many mouse counts in one frame counts as fully moving. */
    static final double BUSY_COUNTS = 1.0;

    private SteerBlend() {
    }

    /**
     * Advances the calm by one frame.
     *
     * @param previous    the calm of the last frame, 0..1
     * @param userMoveDeg the player's own angular movement this frame, degrees
     * @param perCount    degrees the camera turns for one mouse count
     * @param dt          frame time, seconds; with none passed the old calm does not fade
     * @return 0 for a still mouse, 1 for one that moves a whole count a frame or more
     */
    static double calm(double previous, double userMoveDeg, double perCount, double dt) {
        double now = perCount <= 0 ? 0 : Math.min(1, Math.max(0, userMoveDeg) / (perCount * BUSY_COUNTS));
        return Math.max(now, previous * Math.exp(-Math.max(0, dt) / CALM_SECONDS));
    }
}
