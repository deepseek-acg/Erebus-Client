package dev.erebus.client.module.combat.crystal;

/**
 * When the next crystal goes down while the opponent can't be hurt yet. Placed at once, it stands there until their
 * hurt time is over, half a second in which someone on the move walks two blocks away from it. Against them it is
 * placed just in time for a break the moment they can be hurt again, on the base that is best by then. Someone standing
 * still loses nothing by having it ready early.
 */
public final class LatePlacing {
    /** Blocks a tick, across the ground or up and down, from which an opponent counts as on the move. */
    static final double MOVING = 0.1;
    /** Ticks to spare for the crystal's answer coming a tick late. */
    static final int SPARE = 1;
    /** A hurt from a blast: this many ticks after its click a break lands in full again. */
    public static final int HURT_TICKS = 10;

    private LatePlacing() {
    }

    public static boolean moving(double speed) {
        return speed >= MOVING;
    }

    /**
     * Ticks to hold the place click back, 0 for none: until its crystal, answered after {@code answer} ticks and broken
     * {@code react} ticks later at the soonest, is ready as the hurt time ends at {@code freeTick}.
     */
    public static int wait(int now, int freeTick, int answer, int react) {
        if (freeTick - now > 2 * HURT_TICKS) return 0; // not a hurt time we know anything about
        return Math.max(0, freeTick - Math.max(1, answer) - Math.max(0, react) - SPARE - now);
    }
}
