package dev.erebus.client.terminal;

import java.util.Locale;
import java.util.Map;

/**
 * The terminal's easter eggs: whole lines answered with a joke or a short show over the dashboard. They aren't
 * commands, so help, Tab and "did you mean" never give them away. The terminal only notes which show was asked for and
 * when; the dashboard draws it ({@code gui/dashboard/EggShow}).
 */
public final class EasterEggs {
    /** Something drawn over the dashboard for a moment. */
    public enum Show { NONE, SESAME, LOGO }

    private static final Map<String, String> ANSWERS = Map.of(
            "hi", "wassup",
            "hello", "hoi",
            "minecraft", "minceraft",
            "whoareyou", "a lemon",
            "cheat", "ur already doing that bro",
            "prestige", "garbage");
    private static final Map<String, Show> SHOWS = Map.of(
            "open sesame", Show.SESAME,
            "erebus", Show.LOGO);

    /** Wrong tries at the passphrase after which the answer changes. */
    static final int PIGEON_AFTER = 5;
    static final String REFUSED = "No.";
    static final String PIGEON = "You have failed 5 times. We will be sending a carrier pigeon in order to revoke your "
            + "right to use a keyboard :]";

    private static int failedUnlocks;
    private static Show show = Show.NONE;
    private static long shownAt;

    private EasterEggs() {
    }

    /** Whether the whole of {@code line} is an easter egg. */
    static boolean knows(String line) {
        return ANSWERS.containsKey(said(line)) || SHOWS.containsKey(said(line));
    }

    /** A line as the easter eggs are written: lowercase, with single spaces. */
    private static String said(String line) {
        return line.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /** Answers {@code line} if the whole of it is an easter egg, in any case and spacing; false if it isn't one. */
    static boolean answer(String line, Terminal.Out out) {
        String said = said(line);
        String text = ANSWERS.get(said);
        if (text != null) {
            out.line(text);
            return true;
        }
        Show asked = SHOWS.get(said);
        if (asked == null) return false;
        show = asked;
        shownAt = System.nanoTime();
        return true;
    }

    /** What a wrong or missing passphrase is told; the fifth in a row and every one after it get the pigeon. */
    static String unlockFailed() {
        failedUnlocks = Math.min(PIGEON_AFTER, failedUnlocks + 1);
        return failedUnlocks >= PIGEON_AFTER ? PIGEON : REFUSED;
    }

    /** The right passphrase forgives the wrong ones before it. */
    static void unlocked() {
        failedUnlocks = 0;
    }

    /** The show asked for last; it may be long over ({@link #showSeconds}). */
    public static Show show() {
        return show;
    }

    /** Seconds since {@link #show} was asked for. */
    public static float showSeconds() {
        return (System.nanoTime() - shownAt) / 1e9f;
    }
}
