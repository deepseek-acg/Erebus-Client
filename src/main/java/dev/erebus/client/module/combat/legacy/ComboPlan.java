package dev.erebus.client.module.combat.legacy;

/** How long Sprint Reset's tap lasts, free of game state so it can be tested. */
public final class ComboPlan {
    /** Ticks before the next hit counts that the forward key has to be down again, so the sprint is back for it. */
    private static final int SPRINT_LEAD = 2;

    private ComboPlan() {
    }

    /**
     * Whether the tap ends now: past its short end once they are {@code keep} away, at its long end anyway, and always
     * in time for the next hit, however near they are.
     *
     * @param held        ticks the tap has lasted
     * @param gap         blocks from your eyes to their hitbox, as the game measures reach
     * @param ticksToOpen ticks until your next hit counts; 0 also when the hit that started this never landed
     */
    public static boolean tapOver(int held, int min, int max, double gap, double keep, int ticksToOpen) {
        if (ticksToOpen <= SPRINT_LEAD || held >= max) return true;
        return held >= min && gap >= keep;
    }
}
