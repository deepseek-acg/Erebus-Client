package dev.erebus.arena.client;

/**
 * When to press the sword's key again: once the hands have been free, without the sword in them, for long enough that
 * no module is about to put it back. A person does this without thinking. Left alone, two modules that borrow the
 * hands from each other can end with neither of them giving the sword back, and a fighter without one does nothing.
 */
final class SwordBack {
    /** Ticks to wait; Crystal Aura puts the sword back by itself after 10. */
    static final int WAIT = 15;

    private int free;

    /** One client tick. True when the key is due; then it waits again before the next press. */
    boolean tick(boolean handsFree, boolean holdingSword) {
        if (!handsFree || holdingSword) {
            free = 0;
            return false;
        }
        if (++free < WAIT) return false;
        free = 0;
        return true;
    }
}
