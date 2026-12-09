package dev.erebus.client.debug;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * A module's event recording for the terminal: what it decided and did, one line per event, kept in memory only while
 * someone asked for it ({@code rec} in the module's terminal command). Off, {@link #add} does nothing, so a module can
 * call it from its hot paths; on, the newest {@link #CAPACITY} lines are kept and the oldest dropped. Nothing is written
 * to disk or sent anywhere.
 */
public final class Trace {
    /** Lines kept per module: about a minute of a busy fight. */
    public static final int CAPACITY = 400;

    /** Client ticks since the game started, so lines from different modules can be read against each other. */
    private static long clientTicks;

    /**
     * One recorded event: the client tick it last happened on, what happened, and how many times in a row it did (a
     * held key that keeps being refused would otherwise fill the recording with one line).
     */
    public record Entry(long tick, String text, int times) {
        /** The text, with the count when it happened more than once in a row. */
        public String shown() {
            return times > 1 ? text + " (×" + times + ")" : text;
        }
    }

    private final ArrayDeque<Entry> entries = new ArrayDeque<>();
    private boolean on;

    /** Counts a client tick; called once at the start of every client tick. */
    public static void tick() {
        clientTicks++;
    }

    /** The current client tick, as the lines are stamped with. */
    public static long now() {
        return clientTicks;
    }

    public boolean on() {
        return on;
    }

    public void start() {
        on = true;
    }

    public void stop() {
        on = false;
    }

    public void clear() {
        entries.clear();
    }

    public int size() {
        return entries.size();
    }

    /** Records a line, when recording; the same line as the last one only counts it again. */
    public void add(String text) {
        if (!on) return;
        Entry last = entries.peekLast();
        if (last != null && last.text().equals(text)) {
            entries.removeLast();
            entries.addLast(new Entry(clientTicks, text, last.times() + 1));
            return;
        }
        if (entries.size() >= CAPACITY) entries.removeFirst();
        entries.addLast(new Entry(clientTicks, text, 1));
    }

    /** The newest {@code n} lines, oldest first. */
    public List<Entry> last(int n) {
        List<Entry> all = new ArrayList<>(entries);
        return all.subList(Math.max(0, all.size() - n), all.size());
    }
}
