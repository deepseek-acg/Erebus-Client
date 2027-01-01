package dev.erebus.client.bot;

/**
 * Whose turn it is with the walking keys. Nobody asks for them: a module or the player simply sets one, and the
 * {@link Feet} then keep off all of them for a moment.
 */
public final class WalkTurn {
    /** Ticks the Feet keep off after somebody else set a key, the tick it was set on included. */
    public static final int KEEP_OFF = 6;

    private int offUntil;

    /**
     * A walking key was set.
     *
     * @param ours       by the Feet themselves
     * @param screenOpen while a screen has every key up, so it says nothing about who wants to walk
     */
    public void pressed(int tick, boolean ours, boolean screenOpen) {
        if (!ours && !screenOpen) offUntil = tick + KEEP_OFF;
    }

    /** Whether the Feet may set the keys on this tick. */
    public boolean ours(int tick) {
        return tick >= offUntil;
    }
}
