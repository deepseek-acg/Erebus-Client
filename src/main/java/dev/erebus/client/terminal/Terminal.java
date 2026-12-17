package dev.erebus.client.terminal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Client &gt; Terminal page's engine: the scrollback, the command history and the commands. It lives outside the
 * page so closing the dashboard keeps what was typed and printed, like a real terminal left open in the background.
 *
 * <p>Commands only read the game and change Erebus's own state (modules, settings, HUD, macros, config): they never
 * send a packet themselves. What they set up does act once the menu closes (a module switched on, a macro run), so
 * leaving the terminal open in a fight is only as safe as those are.
 */
public final class Terminal {
    /** How a line is drawn. */
    public enum Kind { INPUT, OUT, DIM, HEAD, OK, WARN, ERROR }

    public record Line(String text, Kind kind) {
    }

    static final int MAX_LINES = 2000;
    static final int MAX_HISTORY = 200;

    private static final List<Line> LINES = new ArrayList<>();
    private static final List<String> HISTORY = new ArrayList<>();
    /** Every name and alias, lowercase, to its command. */
    private static final Map<String, Command> BY_NAME = new LinkedHashMap<>();
    /** The commands in the order they were added (help lists them this way). */
    private static final List<Command> COMMANDS = new ArrayList<>();
    /** Bumped on every change to the scrollback, so the view knows when to follow the bottom. */
    private static int revision;

    static {
        Commands.registerAll();
        print("Erebus terminal. Type help for commands, Tab to complete, Up/Down for history.", Kind.DIM);
    }

    private Terminal() {
    }

    static void register(Command c) {
        COMMANDS.add(c);
        BY_NAME.put(c.name.toLowerCase(Locale.ROOT), c);
        for (String a : c.aliases) BY_NAME.put(a.toLowerCase(Locale.ROOT), c);
    }

    public static List<Command> commands() {
        return Collections.unmodifiableList(COMMANDS);
    }

    /** The command called {@code name} (or with that alias), any case; null for none. */
    public static Command command(String name) {
        return name == null ? null : BY_NAME.get(name.toLowerCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ scrollback

    public static List<Line> lines() {
        return Collections.unmodifiableList(LINES);
    }

    public static int revision() {
        return revision;
    }

    public static void print(String text, Kind kind) {
        // a multi-line string becomes several lines, so the view can wrap and scroll each one
        for (String part : text.split("\n", -1)) LINES.add(new Line(part, kind));
        while (LINES.size() > MAX_LINES) LINES.remove(0);
        revision++;
    }

    public static void clear() {
        LINES.clear();
        revision++;
    }

    // ------------------------------------------------------------------ history

    public static List<String> history() {
        return Collections.unmodifiableList(HISTORY);
    }

    // ------------------------------------------------------------------ running

    /** What the echo shows in place of a hidden command's arguments: a fixed mask, so not even their length shows. */
    static final String MASK = "••••••••";

    /**
     * Runs one line as typed: echoes it, runs the command, prints what it says (or why it couldn't). A hidden
     * command's arguments (the unlock passphrase) are masked in the echo and the line is kept out of the history, so
     * neither the scrollback nor Up brings it back.
     */
    public static void run(String input) {
        String line = input == null ? "" : input.strip();
        int sp = line.indexOf(' ');
        String name = sp < 0 ? line : line.substring(0, sp);
        String rest = sp < 0 ? "" : line.substring(sp + 1).strip();
        Command c = command(name);
        boolean secret = c != null && c.hidden;
        print("> " + (secret && !rest.isEmpty() ? name + " " + MASK : line), Kind.INPUT);
        if (line.isEmpty()) return;
        if (!secret && (HISTORY.isEmpty() || !HISTORY.get(HISTORY.size() - 1).equals(line))) HISTORY.add(line);
        while (HISTORY.size() > MAX_HISTORY) HISTORY.remove(0);
        if (c == null) {
            unknown(name);
            return;
        }
        Out out = new Out();
        try {
            c.run.run(new Args(rest), out);
        } catch (Args.Problem p) {
            print(p.getMessage(), Kind.ERROR);
            if (p.showUsage) print("Usage: " + c.usage(), Kind.DIM);
        } catch (RuntimeException e) {
            // a command that broke shouldn't take the dashboard down with it
            print(c.name + " failed: " + e, Kind.ERROR);
        }
    }

    /** The answer to a name that isn't a command, also given by a hidden command that won't run for this input. */
    static void unknown(String name) {
        List<String> names = new ArrayList<>();
        for (Command visible : COMMANDS) {
            if (visible.hidden) continue;
            names.add(visible.name.toLowerCase(Locale.ROOT));
            for (String alias : visible.aliases) names.add(alias.toLowerCase(Locale.ROOT));
        }
        String near = Parse.closest(name, names);
        String hint = near != null ? ". Did you mean " + near + "?" : ". Type help for the list.";
        print("Unknown command: " + name + hint, Kind.ERROR);
    }

    /**
     * Completions for the whole input line as typed so far: each is the full line it would become. The command name
     * first, then whatever the command completes for its arguments.
     */
    public static List<String> complete(String input) {
        String line = input == null ? "" : input.stripLeading();
        int sp = line.indexOf(' ');
        List<String> out = new ArrayList<>();
        if (sp < 0) {
            String lower = line.toLowerCase(Locale.ROOT);
            for (Command c : COMMANDS) {
                if (!c.hidden && c.name.toLowerCase(Locale.ROOT).startsWith(lower)) out.add(c.name + " ");
            }
            return out;
        }
        Command c = command(line.substring(0, sp));
        if (c == null || c.complete == null) return out;
        String head = line.substring(0, sp + 1);
        for (String s : c.complete.complete(line.substring(sp + 1))) out.add(head + s);
        return out;
    }

    /** What a command prints. */
    public static final class Out {
        public void line(String s) {
            print(s, Kind.OUT);
        }

        public void dim(String s) {
            print(s, Kind.DIM);
        }

        public void head(String s) {
            print(s, Kind.HEAD);
        }

        public void ok(String s) {
            print(s, Kind.OK);
        }

        public void warn(String s) {
            print(s, Kind.WARN);
        }

        public void error(String s) {
            print(s, Kind.ERROR);
        }

        /** A "label  value" row, the labels lined up by padding (the font isn't monospaced, so the view aligns them). */
        public void row(String label, Object value) {
            print(label + "\t" + value, Kind.OUT);
        }
    }
}
