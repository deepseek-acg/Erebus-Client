package dev.erebus.client.module.combat.legacy;

/** When Sword Block's sword is up, free of game state so it can be tested. */
public final class BlockPlan {
    /** Ticks before a hit counts at which the sword has to be coming down: the game drops a click made while it is up. */
    private static final int LOWER_AT = 1;

    private BlockPlan() {
    }

    /**
     * Whether the sword should be up this tick.
     *
     * @param held        you hold the use key yourself
     * @param left        ticks left of the block after your last hit
     * @param fighting    a click on someone in reach is coming
     * @param ticksToOpen ticks until that click counts
     */
    public static boolean up(boolean held, int left, boolean fighting, int ticksToOpen) {
        if (fighting && ticksToOpen <= LOWER_AT) return false;
        return held || left > 0;
    }
}
