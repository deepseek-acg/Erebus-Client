package dev.erebus.client.terminal;

import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.Setting;
import dev.erebus.client.setting.TextSetting;
import dev.erebus.client.util.Colors;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * The terminal's text handling, kept free of the game so it can be tested: matching names that have spaces in them
 * ("Auto Totem", "Keep hotbar slot") at the start of what was typed, completing them, and reading and showing setting
 * values.
 */
public final class Parse {
    private Parse() {
    }

    /** Lowercase letters and digits only: "Auto Totem", "auto_totem" and "autototem" are all "autototem". */
    public static String compact(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** What a name at the start of the input matched, and the text after it. */
    public record Match<T>(T item, String name, String rest) {
    }

    /**
     * The item whose name the input starts with, followed by a space or the end. Names can have spaces, so the longest
     * matching name wins; a first word written without the spaces ("autototem") matches too. Null for none.
     */
    public static <T> Match<T> match(String input, Collection<T> items, Function<T, List<String>> names) {
        String in = input.strip();
        Match<T> best = null;
        for (T item : items) {
            for (String n : names.apply(item)) {
                int len = prefixLength(in, n);
                if (len < 0 || (len < in.length() && in.charAt(len) != ' ')) continue; // "Auto TotemX" isn't the name
                if (best == null || n.length() > best.name().length()) best = new Match<>(item, n, in.substring(len).strip());
            }
        }
        if (best != null) return best;
        int sp = in.indexOf(' ');
        String first = compact(sp < 0 ? in : in.substring(0, sp));
        if (first.isEmpty()) return null;
        for (T item : items) {
            for (String n : names.apply(item)) {
                if (compact(n).equals(first)) return new Match<>(item, n, sp < 0 ? "" : in.substring(sp + 1).strip());
            }
        }
        return null;
    }

    /**
     * How much of {@code in} the name takes, letters matched without case and any run of spaces standing for the
     * name's single spaces ("auto  totem" is "Auto Totem"): the index just past it, or -1 when it isn't at the start.
     */
    static int prefixLength(String in, String name) {
        int i = 0, j = 0;
        while (j < name.length()) {
            if (name.charAt(j) == ' ') {
                if (i >= in.length() || in.charAt(i) != ' ') return -1;
                while (i < in.length() && in.charAt(i) == ' ') i++;
                while (j < name.length() && name.charAt(j) == ' ') j++;
            } else {
                if (i >= in.length() || Character.toLowerCase(in.charAt(i)) != Character.toLowerCase(name.charAt(j))) return -1;
                i++;
                j++;
            }
        }
        return i;
    }

    /**
     * Completions of {@code input} by the items' names. Once a whole name and a space are typed, {@code next} completes
     * what follows (null: nothing does), and its completions come back with the name in front.
     */
    public static <T> List<String> complete(String input, Collection<T> items, Function<T, List<String>> names,
                                            BiFunction<T, String, List<String>> next) {
        List<String> out = new ArrayList<>();
        Match<T> m = match(input, items, names);
        if (m != null && next != null) {
            String body = input.stripTrailing();
            int len = prefixLength(body, m.name());
            if (len >= 0 && input.length() > len) { // the name and a space are typed: complete what follows
                for (String s : next.apply(m.item(), body.substring(len).strip())) out.add(m.name() + " " + s);
                return out;
            }
        }
        String lower = input.toLowerCase(Locale.ROOT);
        String c = compact(input);
        for (T item : items) {
            String n = names.apply(item).get(0);
            if (n.toLowerCase(Locale.ROOT).startsWith(lower) || compact(n).startsWith(c)) out.add(next != null ? n + " " : n);
        }
        return out;
    }

    /** Completions of a word from a fixed list. */
    public static List<String> words(String input, Collection<String> words) {
        List<String> out = new ArrayList<>();
        String lower = input.toLowerCase(Locale.ROOT);
        for (String w : words) if (w.toLowerCase(Locale.ROOT).startsWith(lower)) out.add(w);
        return out;
    }

    /** The name in {@code names} at most two typos from {@code typed}, or null. */
    public static String closest(String typed, Collection<String> names) {
        String best = null;
        int bestD = 3;
        String t = typed.toLowerCase(Locale.ROOT);
        for (String n : names) {
            int d = distance(t, n.toLowerCase(Locale.ROOT));
            if (d < bestD) {
                bestD = d;
                best = n;
            }
        }
        return best;
    }

    static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }

    // ------------------------------------------------------------------ values

    /** True/false from on/off, yes/no, true/false, 1/0; null for anything else. */
    public static Boolean bool(String s) {
        return switch (s.strip().toLowerCase(Locale.ROOT)) {
            case "on", "true", "yes", "1", "enable", "enabled" -> true;
            case "off", "false", "no", "0", "disable", "disabled" -> false;
            default -> null;
        };
    }

    /** Parses a number; null if it isn't one. */
    public static Double number(String s) {
        try {
            double d = Double.parseDouble(s.strip());
            return Double.isFinite(d) ? d : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A setting's value as the terminal shows it. */
    public static String format(Setting<?> s) {
        // what was set, which Advanced mode keeps while it uses a minor setting's safe value instead
        if (s instanceof BoolSetting b) return b.chosen() ? "on" : "off";
        if (s instanceof NumberSetting n) return n.format();
        if (s instanceof RangeSetting r) return r.format();
        if (s instanceof ColorSetting c) return Colors.toHex(c.get(), true);
        if (s instanceof KeybindSetting k) return k.isBound() ? "key " + k.get() : "none";
        if (s instanceof TextSetting t) return t.get().isEmpty() ? "(empty)" : "\"" + t.get() + "\"";
        return String.valueOf(s.chosen());
    }

    /**
     * After {@link #set}: a note when a number typed for a slider or range was past its ends and was kept inside them,
     * so a clamped value doesn't look like a typo was taken. Null when it was in range.
     */
    public static String outside(Setting<?> s, String text) {
        double lo, hi;
        if (s instanceof NumberSetting n) {
            lo = n.min;
            hi = n.max;
        } else if (s instanceof RangeSetting r) {
            lo = r.min;
            hi = r.max;
        } else {
            return null;
        }
        for (String part : rangeParts(text)) {
            Double d = number(part);
            if (d != null && (d < lo || d > hi)) return trim(d) + " is outside " + trim(lo) + " to " + trim(hi) + ". Clamped to the allowed range.";
        }
        return null;
    }

    /** "60 160", "60-160", "60..160" and "60, 160" all as {"60", "160"} (a minus sign on a number stays). */
    static String[] rangeParts(String text) {
        return text.replace("..", " ").replace(",", " ").replaceAll("(?<=\\d)\\s*-\\s*(?=-?\\d)", " ").trim().split("\\s+");
    }

    /** What kind of value a setting takes, for errors and "info". */
    public static String kind(Setting<?> s) {
        if (s instanceof BoolSetting) return "on or off";
        if (s instanceof NumberSetting n) return "a number from " + trim(n.min) + " to " + trim(n.max);
        if (s instanceof RangeSetting r) return "two numbers from " + trim(r.min) + " to " + trim(r.max) + " (low then high)";
        if (s instanceof ModeSetting m) return "one of " + String.join(", ", m.modes());
        if (s instanceof ColorSetting) return "a color like #FF7457F5 or #7457F5";
        if (s instanceof KeybindSetting) return "a key name like R, F4 or right shift, or none";
        if (s instanceof TextSetting t) return "text, up to " + t.maxLength + " characters";
        return "a value";
    }

    private static String trim(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    /**
     * Sets a setting from typed text. Returns null when it was set, or what's wrong with the text. Keybinds go through
     * {@code key}, which turns a key name into its code (null: not a key), so this stays free of the game.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static String set(Setting<?> s, String text, Function<String, Integer> key) {
        String v = text.strip();
        if (v.isEmpty()) return "Enter a value: " + kind(s) + ".";
        if (s instanceof BoolSetting b) {
            Boolean on = v.equalsIgnoreCase("toggle") ? Boolean.valueOf(!b.get()) : bool(v);
            if (on == null) return "\"" + v + "\" is not on or off.";
            b.set(on);
            return null;
        }
        if (s instanceof NumberSetting n) {
            Double d = number(v);
            if (d == null) return "\"" + v + "\" is not a number.";
            n.set(d);
            return null;
        }
        if (s instanceof RangeSetting r) {
            String[] parts = rangeParts(v);
            Double lo = number(parts[0]), hi = parts.length > 1 ? number(parts[1]) : lo;
            if (lo == null || hi == null || parts.length > 2) return "Enter two numbers: low then high, such as 60 160.";
            r.set(new RangeSetting.Range(lo, hi));
            return null;
        }
        if (s instanceof ModeSetting m) {
            String found = null;
            for (String mode : m.modes()) if (mode.equalsIgnoreCase(v) || compact(mode).equals(compact(v))) found = mode;
            if (found == null) {
                for (String mode : m.modes()) {
                    if (compact(mode).startsWith(compact(v))) {
                        if (found != null) return "\"" + v + "\" could be " + found + " or " + mode + ".";
                        found = mode;
                    }
                }
            }
            if (found == null) return "No mode \"" + v + "\". Expected " + kind(s) + ".";
            m.set(found);
            return null;
        }
        if (s instanceof ColorSetting c) {
            Integer col = Colors.parseHex(v);
            if (col == null) return "\"" + v + "\" is not a color. Expected " + kind(s) + ".";
            c.set(col);
            return null;
        }
        if (s instanceof KeybindSetting k) {
            Integer code = v.equalsIgnoreCase("none") ? Integer.valueOf(KeybindSetting.NONE) : key.apply(v);
            if (code == null) return "\"" + v + "\" is not a key name.";
            k.set(code);
            return null;
        }
        if (s instanceof TextSetting t) {
            String unq = v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"") ? v.substring(1, v.length() - 1) : v;
            ((Setting) t).set(unq);
            return null;
        }
        return "This setting cannot be changed from the terminal.";
    }
}
