package dev.erebus.client;

/**
 * The rules behind 1.8 combat mode, with no game state so they can be tested: what a click's charge is, which modules
 * the mode rules out, and which saved on/off states are kept for when it is off.
 */
public final class CombatRules {
    private CombatRules() {
    }

    /** The charge a click gets: the whole of it on a server with no attack cooldown. */
    public static float charge(boolean onePointEight, float actual) {
        return onePointEight ? 1f : actual;
    }

    /** Whether a module that needs something newer than 1.8 is ruled out right now. */
    public static boolean blocked(boolean onePointEight, boolean modernOnly) {
        return onePointEight && modernOnly;
    }

    /** Whether a saved on/off is kept for later instead of applied now: it is on, and the mode rules the module out. */
    public static boolean keepOff(boolean onePointEight, boolean savedOn, boolean modernOnly) {
        return savedOn && blocked(onePointEight, modernOnly);
    }

    /**
     * Whether the config saves a module as on: the player's own state. A mode switching it off keeps the on it had, and
     * a module another one only borrowed for a moment doesn't become the player's on.
     */
    public static boolean savedOn(boolean enabled, boolean suspended, boolean lent) {
        return (enabled || suspended) && !lent;
    }
}
