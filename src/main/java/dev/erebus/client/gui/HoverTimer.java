package dev.erebus.client.gui;

/** Tells when the mouse has rested on one thing long enough for its tooltip. */
final class HoverTimer {
    /** How long the mouse has to rest, in ms. */
    private static final long REST_MS = 450;

    private Object key;
    private long since;
    private boolean seenThisFrame;

    /** Whether the tooltip of the thing known by {@code hovered} is due, the mouse being on it at {@code now}. */
    boolean hover(Object hovered, long now) {
        // by value: a key put together from text is a new object every frame
        if (!hovered.equals(key)) {
            key = hovered;
            since = now;
        }
        seenThisFrame = true;
        return now - since >= REST_MS;
    }

    /** Ends a frame; one in which nothing was hovered makes the next hover start over. */
    void endFrame() {
        if (!seenThisFrame) key = null;
        seenThisFrame = false;
    }
}
