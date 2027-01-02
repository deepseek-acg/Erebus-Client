package dev.erebus.client.bot;

import org.jetbrains.annotations.Nullable;

/**
 * How charged somebody's sword is, told from the swings seen: the server keeps their charge to itself, but their arm
 * can be watched. Any swing counts, since a sword hit looks like any other. Taking another item in hand empties it too,
 * as the game has it for everybody.
 *
 * <p>Pure: it is fed what the entity shows each tick.
 */
public final class Swings {
    private boolean swinging;
    private int swingTime;
    private @Nullable Object held;
    /** Whether it was ever seen to empty, and the tick it last did. */
    private boolean seen;
    private int emptyAt;

    /**
     * Once a tick.
     *
     * @param swinging  whether their arm is swinging
     * @param swingTime ticks since that swing started; of no meaning while not swinging
     * @param held      the kind of item in their main hand
     */
    public void tick(int tick, boolean swinging, int swingTime, Object held) {
        // a swing before the last one's animation ended only shows as the count starting over
        boolean swung = swinging && (!this.swinging || swingTime < this.swingTime);
        if (swung || this.held != null && !this.held.equals(held)) {
            seen = true;
            emptyAt = tick;
        }
        this.held = held;
        this.swinging = swinging;
        this.swingTime = swingTime;
    }

    /**
     * 0 right after a swing or a change of item to 1 when charged again; 1 when neither was seen.
     *
     * @param attackSpeed swings a second with what they hold, as the attribute has it
     */
    public float charge(int tick, double attackSpeed) {
        return seen ? (float) Math.min(1, (tick - emptyAt) * attackSpeed / 20) : 1;
    }
}
