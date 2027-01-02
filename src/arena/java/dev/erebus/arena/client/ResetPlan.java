package dev.erebus.arena.client;

import dev.erebus.client.bot.MealPlan;

/** When a fighter gets away from the opponent, when it eats, and when it goes on fighting. */
final class ResetPlan {
    enum Act {
        /** A pearl away. */
        LEAVE,
        /** A golden apple. */
        EAT,
        FIGHT
    }

    /** Below this much health and absorption together it leaves, in half hearts. */
    private static final double LOW = 10;

    private ResetPlan() {
    }

    /**
     * What it wants. Whether it can is for the hands to say, and if not it fights on.
     *
     * @param health  in half hearts, without the absorption
     * @param nearest blocks to the opponent. Leaving is for making room to eat, so with room there is no need to
     * @param healing whether the last apple still heals us. A totem's regeneration is no reason to wait: it lasts 45
     *                seconds, and right after a pop is when it leaves. Waiting, it came back without having eaten
     */
    static Act next(float health, float absorption, double nearest, boolean healing) {
        if (MealPlan.eat(health, MealPlan.HEALTH, nearest, MealPlan.ROOM, healing)) return Act.EAT;
        return health + absorption < LOW && nearest < MealPlan.ROOM ? Act.LEAVE : Act.FIGHT;
    }
}
