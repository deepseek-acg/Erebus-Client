package dev.erebus.client.module.movement;

/**
 * Keeps the turn before a block from being as large as the one before the last block. The camera moves in whole mouse
 * counts, so two turns of a bridge now and then come out exactly alike, and Grim takes a turn of more than two degrees
 * that is the same to four digits before two blocks for a made-up one (DuplicateRotPlace). A single count more, a
 * seventh of a degree, tells them apart.
 *
 * <p>Pure: it is told the yaw turned in each tick's movement packet, and when a block goes in.
 */
final class YawSteps {
    /** Turns from this size on are kept apart, in degrees: Grim looks at those over 2. */
    private static final double LEAST = 1.8;
    /** How far apart two turns are kept, in degrees. */
    static final double APART = 0.01;

    /** An aim this far past 180, in degrees, stays on the side of it the camera is on. */
    private static final double NEAR_SEAM = 1;
    /** How far beside 180 it goes then: two mouse counts. */
    static final double BESIDE_SEAM = 0.3;

    private static final double NONE = -1;

    /** The last two turns sent. */
    private double latest = NONE, before = NONE;
    /**
     * The turns the last block may have been checked with: the one before its tick's if it came in first, its own
     * tick's, or the one after if it came in late, as an uneven connection has it.
     */
    private double[] placed = {NONE, NONE, NONE};
    /** The same for the block before it: the turn after the last block is one that block may be checked with. */
    private double[] earlier = placed;

    /** The mouse counts to turn on by so that a turn of {@code step} degrees is unlike those of the last block. */
    int counts(double step, double perCount) {
        if (step < LEAST || perCount <= 0) return 0;
        int more = 0;
        while (taken(step + more * perCount)) more++;
        return more;
    }

    /**
     * A yaw to aim at instead of {@code yaw}, coming from {@code from}, that does not cross from 180 to -180 for a
     * small correction. NoCheatPlus compares the yaw at a block with the one a tick later as plain numbers, so a tenth
     * of a degree over that seam is a turn of 360 there (BLOCKPLACE_SCAFFOLD, Rotate). Bridging due south keeps the
     * camera right on it.
     */
    static double offSeam(double yaw, double from) {
        double to = Math.IEEEremainder(yaw, 360), was = Math.IEEEremainder(from, 360);
        double side = was < 0 ? -1 : 1;
        if (180 - Math.abs(to) > (to * side < 0 ? NEAR_SEAM : BESIDE_SEAM)) return yaw;
        return side * (180 - BESIDE_SEAM);
    }

    private boolean taken(double step) {
        // two alike in a row: a block on the second may be checked with the first, and the next block with the second
        if (alike(step, latest) || among(step, placed)) return true;
        return placed[2] == NONE && among(step, earlier);
    }

    private static boolean among(double step, double[] turns) {
        for (double t : turns) {
            if (alike(step, t)) return true;
        }
        return false;
    }

    private static boolean alike(double step, double other) {
        return Math.abs(step - other) <= APART;
    }

    /** The yaw a tick's movement packet turns by, in degrees; none leaves the last turn as it was. */
    void sent(double step) {
        if (step == 0) return;
        before = latest;
        latest = step;
        if (placed[1] != NONE && placed[2] == NONE) placed[2] = step;
    }

    /** A block goes in on the tick whose turn was given last. */
    void placed() {
        if (placed[2] == NONE && placed[1] == latest && placed[0] == before) return; // not turned since the last one
        earlier = placed;
        placed = new double[]{before, latest, NONE};
    }
}
