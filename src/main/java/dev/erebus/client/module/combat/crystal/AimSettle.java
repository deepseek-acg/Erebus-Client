package dev.erebus.client.module.combat.crystal;

/**
 * Counts ticks the camera has been settled on a spot's view, independent of the player's own mouse movement.
 *
 * <p>The click gate used to read a whole-player stillness counter. Someone tracking an opponent moves the mouse every
 * tick, so that counter was almost always zero: every click waited an extra tick, and while the mouse kept moving the
 * aura could stall at the last degree of a turn even though the camera was already on the spot. This counts the camera
 * being at the view instead, which is what the settle time is for.
 */
public final class AimSettle {
    /** Degrees the camera may be off the solved view and still count as settled (one smooth mouse count or so). */
    public static final double TOLERANCE = 0.75;

    private int ticks;

    /** One tick's observation: at the view, or not. Not at the view starts the count over. */
    public void tick(boolean atView) {
        ticks = atView ? Math.min(ticks + 1, 1_000_000) : 0;
    }

    /** Whether the camera has been at the view for {@code required} ticks; 0 needs no settle at all. */
    public boolean ready(int required) {
        return required <= 0 || ticks >= required;
    }

    /** A new spot, view or engagement: the count belongs to the old one. */
    public void reset() {
        ticks = 0;
    }
}
