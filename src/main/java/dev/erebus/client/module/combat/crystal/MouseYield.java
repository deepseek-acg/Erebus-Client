package dev.erebus.client.module.combat.crystal;

/**
 * Crystal Aura's memory of a flick of the mouse away from its spot (Yield to mouse). A crystal in progress is still
 * broken before the spot is let go of, and by then the flick itself is long over: at full speed there is always one in
 * progress, so a flick that wasn't remembered would never end the spot. While it is {@link #pending} the camera is the
 * player's, so a crystal the crosshair has left is soon given up ({@link #givesUp}) instead of holding the hands for
 * nothing. The aura {@link #rests} for a moment after the flick before it looks for another spot.
 */
public final class MouseYield {
    /** Ticks after a flick without a new spot. */
    static final int PAUSE = 6;
    /** Ticks a crystal that could be broken may be off the crosshair before it is given up. */
    static final int OFF_TICKS = 2;
    private static final int NEVER = Integer.MIN_VALUE / 2;

    private boolean pending;
    private int flickedAt = NEVER;
    private int offTicks;

    /** The player flicked away from the spot being worked, at client tick {@code now}. */
    public void flick(int now) {
        pending = true;
        flickedAt = now;
        offTicks = 0;
    }

    /** Whether the player flicked away from the spot: it is only being finished, and the camera is theirs. */
    public boolean pending() {
        return pending;
    }

    /**
     * One tick in which the spot's last crystal could be broken: whether to leave it standing and let go. Nothing turns
     * to it any more, so after {@link #OFF_TICKS} ticks off the crosshair it is not waited for. Never without a flick.
     */
    public boolean givesUp(boolean onCrystal) {
        return pending && !onCrystal && ++offTicks >= OFF_TICKS;
    }

    /**
     * Whether the aura still stays out of the way at client tick {@code now}. Counted from the flick, so finishing a
     * crystal that took a while is not followed by a whole pause on top.
     */
    public boolean rests(int now) {
        return now - flickedAt <= PAUSE;
    }

    /** A spot has just been taken: nobody has flicked away from this one. */
    public void newSpot() {
        pending = false;
    }

    /** Forgets the flick: the player's own weapon hit asks for crystals again, or the fight is over. */
    public void clear() {
        pending = false;
        flickedAt = NEVER;
    }
}
