package dev.erebus.client.module.combat.legacy;

/** Which healing Auto Heal uses and when there is room for it, free of game state so it can be tested. */
public final class HealPlan {
    /** What to heal with, quickest first. */
    public enum Way { NONE, HEAD, SPLASH, APPLE, DRINK }

    private HealPlan() {
    }

    /**
     * What to heal with now.
     *
     * @param hp        your health
     * @param at        the health at which healing starts
     * @param emergency the health at which it no longer waits for room
     * @param nearest   blocks to the nearest opponent
     * @param throwRoom how far they have to be for a splash potion, which takes the view down for a moment
     * @param eatRoom   how far they have to be for something eaten or drunk, which takes 1.6 seconds
     * @param head      a golden head is there to use (one click, so it needs no room); the others likewise
     */
    public static Way choose(double hp, double at, double emergency, double nearest, double throwRoom, double eatRoom,
                             boolean head, boolean splash, boolean apple, boolean drink) {
        if (hp > at) return Way.NONE;
        if (head) return Way.HEAD;
        boolean now = hp <= emergency;
        if (splash && (now || nearest >= throwRoom)) return Way.SPLASH;
        if (!now && nearest < eatRoom) return Way.NONE;
        return apple ? Way.APPLE : drink ? Way.DRINK : Way.NONE;
    }
}
