package dev.erebus.client.bot;

/**
 * How charged somebody's sword is, told from the swings seen: the server keeps their charge to itself, but their arm
 * can be watched. Any swing counts, since a sword hit looks like any other.
 *
 * <p>Pure: it is fed what the entity shows each tick.
 */
public final class Swings {
    private boolean swinging, seen;
    private int swingTime, swungAt;

    /**
     * Once a tick.
     *
     * @param swinging  whether their arm is swinging
     * @param swingTime ticks since that swing started; of no meaning while not swinging
     */
    public void tick(int tick, boolean swinging, int swingTime) {
        // a swing before the last one's animation ended only shows as the count starting over
        if (swinging && (!this.swinging || swingTime < this.swingTime)) {
            seen = true;
            swungAt = tick;
        }
        this.swinging = swinging;
        this.swingTime = swingTime;
    }

    /**
     * 0 right after a swing to 1 when charged again; 1 when none was seen.
     *
     * @param attackSpeed swings a second with what they hold, as the attribute has it
     */
    public float charge(int tick, double attackSpeed) {
        return seen ? (float) Math.min(1, (tick - swungAt) * attackSpeed / 20) : 1;
    }
}
