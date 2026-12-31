package dev.erebus.arena;

import com.google.gson.Gson;

/**
 * One finished match, kept as one line of JSON.
 *
 * @param a        fighter A
 * @param b        fighter B
 * @param winner   {@code a}, {@code b} or {@code draw}
 * @param end      {@code death}, {@code both} (dead in the same tick) or {@code time}
 * @param aOnFirst whether A played from the first client
 * @param aWest    whether A started on the west side
 * @param ticks    how long the fight took
 * @param tickMs   the server's average time per tick at the end, to spot an overloaded machine
 */
public record MatchResult(int match, String a, String b, String winner, String end, boolean aOnFirst, boolean aWest,
                          int ticks, Side sideA, Side sideB, double tickMs) {
    private static final Gson GSON = new Gson();

    /**
     * What one side did and how its client ran.
     *
     * @param dealt  health and absorption taken off the other side
     * @param taken  health and absorption lost, to anything
     * @param self   the part of it lost to its own blasts
     * @param pops   totems it popped
     * @param fps    average frames per second
     * @param minFps the worst second
     * @param ping   milliseconds, as the server measures it
     */
    public record Side(float dealt, float taken, float self, int pops, int fps, int minFps, int ping) {
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    /** Reads a line back; throws a {@link RuntimeException} if it isn't a whole one. */
    public static MatchResult fromJson(String line) {
        MatchResult r = GSON.fromJson(line, MatchResult.class);
        if (r == null || r.winner == null || r.sideA == null || r.sideB == null) {
            throw new IllegalArgumentException("not a match result: " + line);
        }
        return r;
    }
}
