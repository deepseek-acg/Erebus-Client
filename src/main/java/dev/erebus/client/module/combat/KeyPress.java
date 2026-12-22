package dev.erebus.client.module.combat;

/**
 * Tells a tap of a key from a hold, by how long it has been down. Pure: the caller hands in the times and the key's
 * state.
 *
 * <p>The game reads the keyboard once a frame, after that frame's ticks. During a lag spike the key still reads as
 * down although it was let go long ago, and counting ticks (several of which catch up in one frame) or the time on the
 * clock would take a short tap for a hold. So the time only counts up to the last frame the keyboard was read
 * <em>after</em>: a key that reads as down in this frame was down when the frame before it was drawn.
 */
final class KeyPress {
    enum Kind {
        /** Down, and not for long enough yet to say. */
        UNDECIDED,
        /** Let go before it counted as a hold, or never pressed (switched on some other way). */
        TAP,
        HOLD
    }

    private Kind kind = Kind.TAP;
    private long pressedAt;
    private long lastFrame;

    /** The key went down at {@code now} (nanoseconds). */
    void press(long now) {
        kind = Kind.UNDECIDED;
        pressedAt = now;
        lastFrame = now;
    }

    /** Not a press that could become a hold. */
    void none() {
        kind = Kind.TAP;
    }

    /** Called once a frame: {@code down} is how the key reads, {@code holdNanos} how long a hold takes. */
    void frame(long now, boolean down, long holdNanos) {
        if (kind == Kind.UNDECIDED) {
            if (!down) kind = Kind.TAP;
            else if (lastFrame - pressedAt >= holdNanos) kind = Kind.HOLD;
        }
        lastFrame = now;
    }

    /** Called between frames: a key that has come up needs no frame to be a tap. */
    void tick(boolean down) {
        if (kind == Kind.UNDECIDED && !down) kind = Kind.TAP;
    }

    Kind kind() {
        return kind;
    }
}
