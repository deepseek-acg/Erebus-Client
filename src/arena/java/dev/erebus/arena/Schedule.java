package dev.erebus.arena;

import java.util.SplittableRandom;

/**
 * Who plays from which client and which side in each match. One client may run a little faster than the other, and the
 * server handles its players in a fixed order, so each fighter gets every client and every side equally often: all four
 * combinations once in every four matches.
 */
public final class Schedule {
    /** How far a start may move from its usual place, in blocks, so no two matches begin exactly alike. */
    static final double MOVE = 2;

    private Schedule() {
    }

    /**
     * One match's set-up.
     *
     * @param aOnFirst whether fighter A plays from the first client
     * @param aWest    whether fighter A starts on the west side
     * @param offsetX  how much nearer (or, below 0, further) both start, the same for both
     * @param offsetZ  how far one start is moved sideways; the other moves the opposite way
     */
    public record Slot(int match, boolean aOnFirst, boolean aWest, double offsetX, double offsetZ) {
    }

    public static Slot slot(int match, long seed) {
        // Random begins nearly the same for neighbouring seeds, and the seeds must not run into each other's matches
        SplittableRandom random = new SplittableRandom(seed * 1_000_003 + match);
        double x = (random.nextDouble() * 2 - 1) * MOVE;
        double z = (random.nextDouble() * 2 - 1) * MOVE;
        return new Slot(match, (match & 1) == 0, (match & 2) == 0, x, z);
    }
}
