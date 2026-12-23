package dev.erebus.client.terminal;

import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.module.Module;
import dev.erebus.client.setting.Setting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** What was typed after a command's name, read from the left: words, numbers, module and setting names. */
public final class Args {
    /** Why a command can't run as typed; {@code showUsage} adds the command's usage line under the message. */
    public static final class Problem extends RuntimeException {
        final boolean showUsage;

        Problem(String message, boolean showUsage) {
            super(message);
            this.showUsage = showUsage;
        }
    }

    private String rest;

    Args(String rest) {
        this.rest = rest.strip();
    }

    public boolean empty() {
        return rest.isEmpty();
    }

    /** Everything not read yet. */
    public String rest() {
        return rest;
    }

    /** The next word, or "" at the end. */
    public String word() {
        int sp = rest.indexOf(' ');
        String w = sp < 0 ? rest : rest.substring(0, sp);
        rest = sp < 0 ? "" : rest.substring(sp + 1).strip();
        return w;
    }

    /** The next word without reading it. */
    public String peek() {
        int sp = rest.indexOf(' ');
        return sp < 0 ? rest : rest.substring(0, sp);
    }

    /** A whole number next, or {@code def} if nothing more was typed. */
    public int integer(int def, int min, int max) {
        if (empty()) return def;
        String w = word();
        Double d = Parse.number(w);
        if (d == null || d != Math.rint(d)) throw new Problem("\"" + w + "\" is not a whole number.", true);
        int v = (int) Math.round(d);
        // a value outside the range is refused, not quietly replaced by the end of it: the player asked for something
        // the command can't do, and should hear why
        if (v < min || v > max) throw new Problem(v + " is outside the range " + min + " to " + max + ".", true);
        return v;
    }

    public static Problem usage(String message) {
        return new Problem(message, true);
    }

    public static Problem fail(String message) {
        return new Problem(message, false);
    }

    /** A module's names: its name, then the names it had before a rename. */
    static List<String> names(Module m) {
        List<String> n = new ArrayList<>();
        n.add(m.name);
        if (!m.label().equals(m.name)) n.add(m.label());
        for (String f : m.formerNames()) n.add(f);
        return n;
    }

    static List<String> names(Setting<?> s) {
        return List.of(s.name, s.id);
    }

    /** A module name next (it may have spaces in it). */
    public Module module() {
        if (empty()) throw usage("Which module?");
        // the open side's modules first: a label both sides have (Auto Clicker) means the one you can see
        List<Module> mods = new ArrayList<>(Erebus.modules().all());
        mods.sort(Comparator.comparing(x -> LegacyMode.blocked(x) != null));
        Parse.Match<Module> m = Parse.match(rest, mods, Args::names);
        if (m == null) {
            List<String> all = new ArrayList<>();
            for (Module mod : Erebus.modules().all()) all.add(mod.name);
            String w = peek();
            String near = Parse.closest(w, all);
            throw fail("No module named \"" + w + "\"." + (near != null ? " Did you mean " + near + "?" : " Type modules for the list."));
        }
        rest = m.rest();
        return m.item();
    }

    /** A setting of {@code settings} next (it may have spaces in it). */
    public Setting<?> setting(List<? extends Setting<?>> settings, String of) {
        if (empty()) throw usage("Which setting of " + of + "?");
        Parse.Match<? extends Setting<?>> m = Parse.match(rest, settings, Args::names);
        if (m == null) {
            List<String> all = new ArrayList<>();
            for (Setting<?> s : settings) all.add(s.name);
            String near = Parse.closest(peek(), all);
            throw fail(of + " has no setting \"" + rest + "\"." + (near != null ? " Did you mean " + near + "?"
                    : " Type info " + of + " for its settings."));
        }
        rest = m.rest();
        return m.item();
    }
}
