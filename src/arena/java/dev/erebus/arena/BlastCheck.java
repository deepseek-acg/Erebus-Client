package dev.erebus.arena;

import com.google.gson.Gson;

/**
 * One blast that really came, beside what the client's picture of the fight had said; one line of JSON. Damage is in
 * half hearts.
 *
 * @param onMe    it hit the player whose client this is, else the opponent
 * @param own     the victim set it off
 * @param fresh   it came outside the victim's hurt time
 * @param deadly  it popped or killed, so {@code lost} is only what was left to lose
 * @param raw     the server's damage before difficulty and armor
 * @param ourRaw  the same blast worked out by the client, with the blocks it knew of at that moment
 * @param lost    what it really took
 * @param full    what the server's {@code raw} takes from this victim as a whole, fresh hit
 * @param best1   the most the picture thought possible a tick earlier; -1 when there was no picture yet
 * @param best5   five ticks earlier
 * @param best10  ten ticks earlier
 * @param atMost5 how bad the picture of five ticks earlier said it could be at worst, unrated spots included
 * @param kind5   what {@code best5} was going to be, empty for nothing
 * @param apart   how far the two players were from each other
 * @param rise    how much higher the victim's feet were than five ticks earlier
 */
public record BlastCheck(int match, boolean anchor, boolean onMe, boolean own, boolean fresh, boolean deadly, float raw,
                         float ourRaw, float lost, float full, float best1, float best5, float best10, float atMost5,
                         String kind5, float apart, float rise) {
    private static final Gson GSON = new Gson();

    public String toJson() {
        return GSON.toJson(this);
    }

    /** Reads a line back; throws a {@link RuntimeException} if it isn't a whole one. */
    public static BlastCheck fromJson(String line) {
        BlastCheck c = GSON.fromJson(line, BlastCheck.class);
        if (c == null || c.kind5 == null) throw new IllegalArgumentException("not a blast: " + line);
        return c;
    }
}
