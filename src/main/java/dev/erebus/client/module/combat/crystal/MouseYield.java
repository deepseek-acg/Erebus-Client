package dev.erebus.client.module.combat.crystal;

/**
 * Crystal Aura's memory of a flick of the mouse away from its spot (Yield to mouse). A crystal in progress is still
 * broken before the spot is let go of, and by then the flick itself is long over: at full speed there is always one in
 * progress, so a flick that wasn't remembered would never end the spot. While it is {@link #pending} the camera is the
 * player's; once the spot is let go of, the aura {@link #rests} for a moment before it looks for another.
 */
public final class MouseYield {
    /** Idle ticks without a new spot after a flick. */
    static final int PAUSE = 6;

    private boolean pending;
    private int pause;

    /** The player flicked away from the spot being worked. */
    public void flick() {
        pending = true;
        pause = PAUSE;
    }

    /** Whether the player flicked away from the spot: it is only being finished, and the camera is theirs. */
    public boolean pending() {
        return pending;
    }

    /** One idle tick: whether the aura still stays out of the way in it. */
    public boolean rests() {
        if (pause <= 0) return false;
        pause--;
        return true;
    }

    /** A spot has just been taken: nobody has flicked away from this one. */
    public void newSpot() {
        pending = false;
    }

    /** Forgets the flick: the player's own weapon hit asks for crystals again, or the fight is over. */
    public void clear() {
        pending = false;
        pause = 0;
    }
}
