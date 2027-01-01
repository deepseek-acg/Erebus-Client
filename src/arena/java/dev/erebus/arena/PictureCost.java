package dev.erebus.arena;

import com.google.gson.Gson;

/**
 * What taking the picture cost in one match, as one line of JSON.
 *
 * @param ticks       pictures taken
 * @param averageMs   milliseconds each, by the clock
 * @param worstMs     the slowest, by the clock
 * @param worstWorkMs the slowest, by the processor time it used: less when the machine was busy with something else
 * @param slowTicks   how many took more than {@link #SLOW_MS} of processor time
 * @param shortTicks  how many left spots unrated because the search ran out of its budget
 */
public record PictureCost(int match, int ticks, double averageMs, double worstMs, double worstWorkMs, int slowTicks,
                          int shortTicks) {
    public static final double SLOW_MS = 5;
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }

    /** Whether {@code line} is one of these rather than a {@link BlastCheck}. */
    static boolean is(String line) {
        return line.contains("\"averageMs\"");
    }

    static PictureCost fromJson(String line) {
        return GSON.fromJson(line, PictureCost.class);
    }
}
