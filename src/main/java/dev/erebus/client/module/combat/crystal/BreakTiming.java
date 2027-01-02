package dev.erebus.client.module.combat.crystal;

/** When to click a break (absolute client tick) and the blast expected then (design §2.5). */
public record BreakTiming(int clickTick, Blast blast) {
    /** What a blast inside their hurt time has to do, over half of what it costs you, to be worth its crystal. */
    static final float WORTH = 1;

    /**
     * Whether to break a crystal inside their hurt time. What it does then is only what it has over the hit they are
     * hurt from, but it doesn't start the time again: the next crystal still lands in full the moment it is over. Held
     * instead, this one is that full blast, and the half second of a knock-up goes by with one crystal where there was
     * time for two.
     *
     * @param now  what it does now
     * @param held what it does as their hurt time ends
     * @param next what the crystal after it does, at the soonest once their hurt time is over
     * @param late ticks that one comes after the hurt time is over ({@link #late})
     * @param self what this blast does to you
     */
    static boolean early(float now, float held, float next, int late, float self) {
        double gain = now - Scoring.SELF_WEIGHT * self;
        // they take a full hit every half second at best: each tick it comes late is that share of one lost
        double then = next * Math.max(0, 1 - late / Scoring.HURT_TICKS);
        return gain >= WORTH && gain + then >= held;
    }

    /**
     * Ticks the next crystal's break comes after {@code freeTick}, this one broken at {@code breakTick}: the next one
     * is placed the tick after at the latest, answered {@code answer} ticks later, and broken {@code react} after that.
     */
    static int late(int breakTick, int freeTick, int answer, int react) {
        return Math.max(0, breakTick + 1 + answer + react - freeTick);
    }
}
