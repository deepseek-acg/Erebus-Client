package dev.erebus.client.gui.dashboard;

/**
 * Where every seed of the terminal's "open sesame" rain is at a given moment. Each seed's path follows from its number
 * alone, so nothing has to be kept between frames and the rain looks the same at any frame rate.
 */
final class SesameRain {
    static final int SEEDS = 150;
    /** Seconds over which the seeds set off. */
    private static final float POURING = 3f;
    /** Seconds the slowest seed takes from the top edge to the bottom one. */
    private static final float SLOWEST = 1.7f;
    private static final float FASTEST = 1f;
    /** Seconds until the last seed is gone. */
    static final float LASTS = POURING + SLOWEST;

    /**
     * One seed: its place as a share of the screen's width and height (a little outside 0 to 1 at both ends of its
     * fall), its turn in radians, half its length in GUI pixels, and whether it's a black one.
     */
    record Seed(float x, float y, float angle, float size, boolean black) {
    }

    private SesameRain() {
    }

    /** Seed {@code i} at {@code t} seconds into the rain, or null while it hasn't set off or once it's gone. */
    static Seed at(int i, float t) {
        float start = POURING * i / SEEDS;
        float fall = FASTEST + (SLOWEST - FASTEST) * chance(i, 1);
        float p = (t - start) / fall;
        if (p < 0f || p > 1f) return null;
        float drift = (chance(i, 2) - 0.5f) * 0.06f;
        // half falling evenly, half speeding up: dropped seeds, not rain
        float y = -0.05f + 1.1f * (0.5f * p + 0.5f * p * p);
        float spin = (chance(i, 3) - 0.5f) * 14f;
        float angle = chance(i, 4) * 6.2832f + spin * p;
        return new Seed(chance(i, 5) + drift * p, y, angle, 2.6f + 1.8f * chance(i, 6), chance(i, 7) < 0.18f);
    }

    /** A fixed number from 0 to 1 for trait {@code trait} of seed {@code i}. */
    private static float chance(int i, int trait) {
        int h = i * 0x9E3779B1 + trait * 0x85EBCA77;
        h = (h ^ (h >>> 15)) * 0x2C1B3C6D;
        h = (h ^ (h >>> 12)) * 0x297A2D39;
        return ((h ^ (h >>> 15)) >>> 8) / (float) (1 << 24);
    }
}
