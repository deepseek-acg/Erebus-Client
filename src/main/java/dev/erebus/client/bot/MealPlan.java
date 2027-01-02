package dev.erebus.client.bot;

/** When the bot eats a golden apple, and when it stops in the middle of one. {@link Meal} does the eating. */
public final class MealPlan {
    /** At or below this health it eats, in half hearts. */
    public static final double HEALTH = 14;
    /** How far off the opponent has to be for it, in blocks: eating slows us down and takes a second and a half. */
    public static final double ROOM = 6;
    /** Ticks an apple takes to eat. */
    private static final int APPLE = 32;
    /** Ticks after which a meal is given up. The server's word that the apple is eaten comes a ping after the last. */
    private static final int LIMIT = 50;
    /** An opponent this near hits us before we have the sword back... */
    private static final double CLOSE = 3.5;
    /** ...which is worth it with this many ticks to go, or fewer. */
    private static final int NEARLY = 10;

    private MealPlan() {
    }

    /**
     * Whether to begin.
     *
     * @param at      the health at or below which to eat
     * @param nearest blocks to the opponent
     * @param room    how many it takes at least
     */
    public static boolean eat(double health, double at, double nearest, double room, boolean regenerating) {
        return health <= at && nearest >= room && !regenerating;
    }

    /**
     * Whether to stop before the apple is eaten.
     *
     * @param ticks   since it began
     * @param nearest blocks to the opponent
     */
    static boolean stop(int ticks, double nearest, boolean handsLost, boolean screenOpen) {
        return handsLost || screenOpen || ticks > LIMIT || nearest <= CLOSE && APPLE - ticks > NEARLY;
    }
}
