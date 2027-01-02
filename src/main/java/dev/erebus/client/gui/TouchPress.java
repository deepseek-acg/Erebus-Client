package dev.erebus.client.gui;

/**
 * Tells a tap, a long press, a drag and a scroll apart, for one finger. A mouse has a button for each of those; a
 * finger only goes down, moves and comes up, so a press has to wait until it is clear what it was meant as.
 */
public final class TouchPress {
    /** How long a finger rests before it counts as a right click. */
    public static final long HOLD_MS = 400;
    /** How far a finger may wander and still be a tap or a long press, in GUI pixels. */
    public static final double SLOP = 5;

    /** WAITING: down, not decided. DRAGGING: it holds a slider or a panel. SPENT: over, only the release is left. */
    private enum State { IDLE, WAITING, DRAGGING, SCROLLING, SPENT }

    /** What a finger's movement means. */
    public enum Move { WAIT, GRAB, DRAG, SCROLL, IGNORE }

    /** What a finger coming up means. */
    public enum Up { TAP, DROP, NOTHING }

    /** Whether something where the finger went down moves with it, going mostly sideways or not. */
    public interface Grip {
        boolean at(double x, double y, boolean sideways);
    }

    private State state = State.IDLE;
    private double x, y, lastY;
    private long since;

    /** The finger went down. */
    public void down(double atX, double atY, long now) {
        state = State.WAITING;
        x = atX;
        y = lastY = atY;
        since = now;
    }

    /** Whether a finger is on the screen. */
    public boolean active() {
        return state != State.IDLE;
    }

    /** The finger is at a new place. GRAB comes once, and asks for a press where the finger went down. */
    public Move move(double toX, double toY, Grip grip) {
        switch (state) {
            case WAITING -> {
                double dx = Math.abs(toX - x), dy = Math.abs(toY - y);
                if (Math.hypot(dx, dy) <= SLOP) return Move.WAIT;
                state = grip.at(x, y, dx > dy) ? State.DRAGGING : State.SCROLLING;
                return state == State.DRAGGING ? Move.GRAB : Move.SCROLL;
            }
            case DRAGGING -> {
                return Move.DRAG;
            }
            case SCROLLING -> {
                return Move.SCROLL;
            }
            default -> {
                return Move.IGNORE;
            }
        }
    }

    /** How far the finger went down since the last call, for a scroll. */
    public double scrolled(double toY) {
        double by = toY - lastY;
        lastY = toY;
        return by;
    }

    /** Whether the finger has rested long enough for a right click; true once per press. */
    public boolean longPress(long now) {
        if (state != State.WAITING || now - since < HOLD_MS) return false;
        state = State.SPENT;
        return true;
    }

    /** The finger came up. */
    public Up up() {
        State was = state;
        state = State.IDLE;
        return was == State.WAITING ? Up.TAP : was == State.DRAGGING ? Up.DROP : Up.NOTHING;
    }

    /** Where the finger went down. */
    public double x() {
        return x;
    }

    public double y() {
        return y;
    }
}
