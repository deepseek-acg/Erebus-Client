package dev.erebus.client.module.combat.legacy;

/**
 * Left Clicker's decisions, free of game state so they can be tested. All of them turn on the ticks until a hit counts
 * again ({@link LegacyHitMemory#ticksToOpen}): a click before that does nothing, and one that waits for the click
 * rhythm after it hands the opponent the next hit.
 */
public final class ClickerPlan {
    private ClickerPlan() {
    }

    /** Whether the click goes out now whatever the rhythm says: their window was shut, and a hit counts from this tick. */
    public static boolean timed(boolean on, boolean wasShut, int ticksToOpen) {
        return on && wasShut && ticksToOpen == 0;
    }

    /**
     * Whether a hit now does nothing: their window is still shut when it arrives, and it isn't a crit into the window of
     * a normal hit (which is stronger, so the difference lands).
     */
    public static boolean wasted(int ticksToOpen, boolean crit, boolean windowIsCrit) {
        return ticksToOpen > 0 && !(crit && !windowIsCrit);
    }

    /**
     * Whether a click that looks wasted goes out all the same, once per hit: the server hasn't answered the hit yet, and
     * if that hit arrived a moment too early it opened no window, so this one lands instead of a whole round trip later.
     */
    public static boolean spare(boolean unanswered, int sinceHit, boolean left) {
        return unanswered && sinceHit > 0 && left;
    }
}
