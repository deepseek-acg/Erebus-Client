package dev.erebus.client.module.combat.crystal;

import net.minecraft.util.Mth;

/**
 * Counts ticks the camera has been settled on a view that can make the next click, independent of the player's own
 * mouse movement.
 *
 * <p>The click gate used to read a whole-player stillness counter. Someone tracking an opponent moves the mouse every
 * tick, so that counter was almost always zero: every click waited an extra tick, and while the mouse kept moving the
 * aura could stall at the last degree of a turn even though the camera was already on the spot. This counts the camera
 * being on a working view instead, which is what the settle time is for.
 *
 * <p>The settle is there so the server already has the view a click is made from. A click goes out in the game's key
 * step, before the same tick's movement packet carries the rotation (MC Minecraft.java:1820 handleKeybinds, then
 * 1831 tickEntities, where the player sends its position and rotation), and the camera only turns between ticks
 * (MC Minecraft.java:1304, after the tick loop). So the tick the camera is first seen at the view, the server still
 * has the rotation of the tick before: a settle of {@code n} ticks needs the view seen on {@code n + 1} ticks in a row,
 * the last of them the click's own.
 */
public final class AimSettle {
    /** Degrees the camera may be off the solved view and still count as settled (one smooth mouse count or so). */
    public static final double TOLERANCE = 0.75;

    private int ticks;
    /** Bumped each time the count starts over, so a jittered settle time can be rolled once per settle. */
    private int epoch;

    /** One tick's observation, at the start of the tick: at the view, or not. Not at the view starts the count over. */
    public void tick(boolean atView) {
        if (!atView && ticks > 0) epoch++;
        ticks = atView ? Math.min(ticks + 1, 1_000_000) : 0;
    }

    /** Which settle this is: it changes whenever the count starts over. */
    public int epoch() {
        return epoch;
    }

    /**
     * Whether the server has had the view for {@code required} ticks by the time a click made this tick reaches it; 0
     * needs no settle at all. This tick's own observation is not on the server yet, so it doesn't count.
     */
    public boolean ready(int required) {
        return required <= 0 || ticks - 1 >= required;
    }

    /** A new spot, view or engagement: the count belongs to the old one. */
    public void reset() {
        ticks = 0;
        epoch++;
    }

    /**
     * Whether a newly solved view is the same one for the settle: within {@link #TOLERANCE} of the old. A re-solve that
     * lands on the same view (the block going down and the crystal's view solved again from the same eye) keeps the
     * count; a camera that hasn't moved doesn't have to settle all over again.
     */
    public static boolean sameView(float yaw, float pitch, float newYaw, float newPitch) {
        return Math.hypot(Mth.wrapDegrees(newYaw - yaw), newPitch - pitch) <= TOLERANCE;
    }
}
