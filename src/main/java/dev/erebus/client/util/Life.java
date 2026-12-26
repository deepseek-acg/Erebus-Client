package dev.erebus.client.util;

import java.lang.ref.WeakReference;

/**
 * Notices that you have a new player: every respawn and dimension change makes one, and its {@code tickCount} starts
 * over at 0. A tick noted from the old player then lies in the future, and "less than N ticks ago" stays true for as
 * long as the last life lasted. A module that keeps such ticks holds one of these and drops them when it reports.
 */
public final class Life {
    /** Weak, so the old player doesn't keep the world it was in in memory. */
    private WeakReference<Object> seen = new WeakReference<>(null);

    /** Whether {@code player} is another one than at the last call. True once for each; never for null (no world). */
    public boolean renewed(Object player) {
        if (player == null || seen.get() == player) return false;
        seen = new WeakReference<>(player);
        return true;
    }
}
