package dev.erebus.client.debug;

/**
 * A module the terminal can look into while you play: its state right now, counters of what it has done, and a
 * recording of its decisions ({@link Trace}). Everything here only reads the module; none of it changes what the module
 * does, presses anything or sends anything.
 */
public interface Debuggable {
    /** Where a module writes its rows: a label and a value, as the terminal lines them up. */
    interface Rows {
        void row(String label, Object value);
    }

    /** The module's recording (off until the terminal starts it). */
    Trace trace();

    /** One line on what a recording of this module holds, shown when it starts. */
    String traceWhat();

    /** What the module is doing right now. */
    void debugState(Rows out);

    /** Counters since the module was last switched on or the stats were cleared. */
    void debugStats(Rows out);

    /** Starts the counters over. */
    void resetStats();
}
