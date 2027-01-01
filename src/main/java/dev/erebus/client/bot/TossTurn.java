package dev.erebus.client.bot;

import java.util.function.IntSupplier;

/**
 * When a pearl that is being aimed leaves the hand, and when the {@link Toss} stops trying: something else may turn the
 * camera or keep the hand, and a fighter that stands there aiming for good is as good as dead. After giving up it rests
 * for a moment, so the next throw isn't lost to the same thing at once.
 */
final class TossTurn {
    /** Ticks a throw may take to get away. */
    static final int PATIENCE = 9;
    /** Ticks without a new throw after giving up, the one it gave up on not included. */
    static final int REST = 5;
    /** How near the view has to be to the throw's, in degrees. */
    private static final double YAW_OFF = 5, PITCH_OFF = 4;
    /** Steeper than this a pearl comes down next to us whichever way we face. */
    private static final float DOWN = 78;

    enum Act {WAIT, THROW, GIVE_UP}

    private final IntSupplier clock;
    private int waited;
    private boolean gaveUp;
    private int gaveUpAt;

    /** @param clock counts ticks; the rest is over early when it starts again from a lower number */
    TossTurn(IntSupplier clock) {
        this.clock = clock;
    }

    /**
     * The yaw to turn to for a throw: where we look already when it goes straight down, as turning round for that only
     * costs ticks.
     */
    static float yaw(float yaw, float pitch, float view) {
        return pitch > DOWN ? view : yaw;
    }

    /** Whether it gave up just now, so that no new throw may begin. */
    boolean resting() {
        int since = clock.getAsInt() - gaveUpAt;
        return gaveUp && since >= 0 && since <= REST;
    }

    /** A new throw is wanted: whether it may begin, which it may not while resting. */
    boolean begin() {
        if (resting()) return false;
        gaveUp = false;
        waited = 0;
        return true;
    }

    /**
     * What to do this tick, asked once on each tick of a throw.
     *
     * @param pearlInHand a pearl is in hand and a click would throw it
     * @param yawOff      degrees from the view to the throw
     * @param pitchOff    likewise: the throw's pitch minus the view's
     * @param pitch       the throw's
     * @param mine        the hands are still ours
     */
    Act next(boolean pearlInHand, double yawOff, double pitchOff, float pitch, boolean mine, boolean screenOpen) {
        if (!mine || screenOpen) return giveUp();
        if (pearlInHand && onIt(yawOff, pitchOff, pitch)) return Act.THROW;
        return ++waited < PATIENCE ? Act.WAIT : giveUp();
    }

    /** The throw is off, here or because it is no longer a good one. The rest begins. */
    Act giveUp() {
        gaveUp = true;
        gaveUpAt = clock.getAsInt();
        return Act.GIVE_UP;
    }

    private static boolean onIt(double yawOff, double pitchOff, float pitch) {
        return Math.abs(pitchOff) < PITCH_OFF && (pitch > DOWN || Math.abs(yawOff) < YAW_OFF);
    }
}
