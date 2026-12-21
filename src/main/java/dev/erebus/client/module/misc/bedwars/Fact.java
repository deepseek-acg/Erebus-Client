package dev.erebus.client.module.misc.bedwars;

/**
 * A piece of knowledge with the time it was last seen: the value and when, in milliseconds. Its age is always shown
 * next to it on the sheet, so an old fact reads as old and is never passed off as current.
 */
public record Fact<T>(T value, long seenAt) {
    /** "now" under 2 seconds, "12 s ago" under a minute, "3 min ago" after that. */
    public String age(long now) {
        long sec = Math.max(0, (now - seenAt) / 1000);
        if (sec < 2) return "now";
        if (sec < 60) return sec + " s ago";
        return (sec / 60) + " min ago";
    }

    /** Whether this fact was seen within {@code windowMillis} of {@code now}. */
    public boolean fresh(long now, long windowMillis) {
        return now - seenAt <= windowMillis;
    }
}
