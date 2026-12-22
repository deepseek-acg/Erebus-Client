package dev.erebus.client.module.combat.dtap;

/**
 * The slot record behind Auto Double Hand: what was picked, whether this module should still be holding the hands, and
 * whether the player's slot is still to be put back. Pure, so the switch/hold/restore table can be tested.
 *
 * <p>A queued hotbar key is not a switch yet: in survival the game applies it later in the same tick, so a record made
 * now must survive until the next tick confirms it. {@link #queueSwitch} records exactly that, and {@link #landed}
 * confirms it once the totem slot really is selected.
 */
public final class TapHold {
    public enum State {
        NONE,
        /** The hotbar key is queued: the next tick confirms that the totem slot was selected. */
        SWITCHING,
        /** The totem slot is selected and its hold is running. */
        HELD,
        /** The hold is over; the original slot goes back when the screen and the hands allow it. */
        RELEASING,
        /** Another module took the hands; the original slot goes back once they let go and the danger passes. */
        PENDING
    }

    private State state = State.NONE;
    private int original = -1;
    private int slot = -1;
    private int calm;

    /** Records a switch whose hotbar key has just been queued. The slot selected right now is not checked. */
    public void queueSwitch(int original, int slot) {
        this.state = State.SWITCHING;
        this.original = original;
        this.slot = slot;
        this.calm = 0;
    }

    /** The next tick showed the totem slot selected: the queued key landed. */
    public void landed() {
        if (state == State.SWITCHING) state = State.HELD;
    }

    /** Another module took the hands: keep the record, and put the slot back once they let go. */
    public void lost() {
        if (state != State.NONE && state != State.PENDING) state = State.PENDING;
    }

    /** The hold is over: the original slot may now be put back. */
    public void release() {
        if (state == State.SWITCHING || state == State.HELD) state = State.RELEASING;
    }

    /**
     * Counts one tick of the hold: a threat resets the count, and true means the hold time is up. Only a confirmed
     * hold counts; a queued switch, a release and a pending restore do not.
     */
    public boolean calmOver(boolean threat, int holdTicks) {
        if (state != State.HELD) return false;
        if (threat) {
            calm = 0;
            return false;
        }
        return ++calm >= holdTicks;
    }

    /** Whether this record still calls for the InputLock; the module checks the actual owner separately. */
    public boolean shouldHoldLock() {
        return state == State.SWITCHING || state == State.HELD || state == State.RELEASING;
    }

    public State state() {
        return state;
    }

    /** The slot the player had, or -1. */
    public int original() {
        return original;
    }

    /** The totem slot this module picked, or -1. */
    public int slot() {
        return slot;
    }

    /** Drops the record without putting anything back. */
    public void clear() {
        state = State.NONE;
        original = -1;
        slot = -1;
        calm = 0;
    }
}
