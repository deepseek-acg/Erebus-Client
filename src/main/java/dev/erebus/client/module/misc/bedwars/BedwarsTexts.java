package dev.erebus.client.module.misc.bedwars;

import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads BedWars1058's English texts and the small variants that servers close to it (BedWars1058 forks and retextured
 * setups) use: sidebar team and next-event lines, chat event lines (bed destruction, kills, eliminations, upgrades,
 * generator tiers, traps) and generator holograms.
 *
 * <p>Colour codes ({@code &x} and {@code §x}) are stripped and extra spaces collapsed before matching, patterns are
 * case-insensitive, the decorative prefixes ("BED DESTRUCTION >", "TEAM ELIMINATED >") are optional, alternative
 * wordings ("broken"/"destroyed", "shot"/"shoot", "triggered"/"set off", "spawns"/"spawning", tier as a number or a
 * Roman numeral) and a few extra check marks are accepted, and patterns anchor on the stable parts of each line. A line
 * that fits none of the known shapes gives null: a server with another language file or heavily edited texts is
 * ignored, never guessed at.
 */
public final class BedwarsTexts {
    private static final Pattern COLOURS = Pattern.compile("[&§][0-9a-fk-orA-FK-OR]");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern TEAM = Pattern.compile(
            "(?i)^([A-Za-z])\\s+(\\S+?)\\s*:?\\s*(\\u2713|\\u2714|\\u2717|\\u2718|\\u2716|\\u2715"
                    + "|\\u2611|\\u2612|\\d{1,2})(\\s*[(\\[]?you[)\\]]?)?$");
    private static final Pattern NEXT_EVENT = Pattern.compile(
            "^((?i:Bed Destruction)|(?i:Diamond (?:II|III|IV))|(?i:Emerald (?:II|III|IV))|(?i:Sudden Death)"
                    + "|(?i:Game End))\\s+in\\s+(\\d{1,3}):(\\d{2})$");
    private static final Pattern BED_BROKEN = Pattern.compile(
            "(?i)^(?:BED DESTRUCTION\\s*>\\s+)?(\\S+)\\s+bed was (?:destroyed|broken) by (.+?)!?$");
    private static final Pattern TEAM_OUT = Pattern.compile(
            "(?i)^(?:TEAM ELIMINATED\\s*>\\s+)?(.+?)\\s+team has been (?:eliminated|defeated)!?$");
    private static final Pattern TRAP_BY = Pattern.compile(
            "(?i)^(.+?)\\s+(?:set off|triggered) by (.+?)(?:\\s+from\\s+(.+?)\\s+team)?!?$");
    private static final Pattern TRAP = Pattern.compile("(?i)^(.+?)\\s+(?:was set off|was triggered)!?$");
    private static final Pattern GENERATOR = Pattern.compile(
            "(?i)^(Diamond|Emerald)\\s+generators have been upgraded to tier (I{1,3}|IV|V|\\d)$");
    private static final Pattern PURCHASE = Pattern.compile("(?i)^(.+?) (?:purchased|bought) (.+?)\\.?$");
    private static final Pattern PICKUP = Pattern.compile(
            "(?i)^(.+?) (?:picked up|collected|grabbed|looted|found) (.+?)\\.?$");
    private static final Pattern FINAL = Pattern.compile("(?i)\\s+FINAL KILL!?\\s*$");
    private static final Pattern K_BEDBUG = Pattern.compile("(?i)^(.+?) was killed by (.+?)'s BedBug[.!]?$");
    private static final Pattern K_GOLEM = Pattern.compile("(?i)^(.+?) was killed by (.+?)'s Iron Golem[.!]?$");
    private static final Pattern K_KNOCK = Pattern.compile("(?i)^(.+?) was knocked into the void by (.+?)[.!]?$");
    private static final Pattern K_LOVE = Pattern.compile("(?i)^(.+?) was hit off by a love bomb from (.+?)[.!]?$");
    private static final Pattern K_FIREBALL = Pattern.compile("(?i)^(.+?) was fireballed by (.+?)[.!]?$");
    private static final Pattern K_PUSH = Pattern.compile("(?i)^(.+?) was pushed by (.+?)[.!]?$");
    private static final Pattern K_SHOOT = Pattern.compile("(?i)^(.+?) was (?:shoot|shot) by (.+?)[.!]?$");
    private static final Pattern K_KILLED = Pattern.compile("(?i)^(.+?) was (?:killed|slain|defeated) by (.+?)[.!]?$");
    private static final Pattern K_VOID = Pattern.compile(
            "(?i)^(.+?) (?:fell into the void|fell to their death)[.!]?$");
    private static final Pattern K_BOMB = Pattern.compile("(?i)^(.+?) was hit off by a bomb[.!]?$");
    private static final Pattern K_DIED = Pattern.compile("(?i)^(.+?) died[.!]?$");
    private static final Pattern HOLO_SINGLE = Pattern.compile("(?i)^(Diamond|Emerald)\\s+(I{1,3}|IV|V)$");
    private static final Pattern HOLO_TIER = Pattern.compile("(?i)^(?:Tier\\s+)?(I{1,3}|IV|V)$");
    private static final Pattern HOLO_SPAWNS = Pattern.compile(
            "(?i)^(?:Spawns|Spawning)\\s+in\\s+(\\d+)\\s*(?:seconds?|s)$");

    private BedwarsTexts() {
    }

    public enum Status { BED, NO_BED, OUT }

    /**
     * A sidebar team line. {@code playersLeft} is the number shown once the bed is gone, 0 for an eliminated team, and
     * -1 while the bed stands (the line shows a tick, not a count).
     */
    public record TeamLine(String letter, String team, Status status, int playersLeft, boolean yours) {
    }

    /** A sidebar next-event line: its name and the time left in seconds. */
    public record NextEvent(String name, int seconds) {
    }

    /** A chat event. Kill causes: killed, void, knock, pushed, love bomb, fireball, bomb, shot, bedbug, golem, died. */
    public sealed interface Event {
        /** A bed broke: {@code team} is null for "Your bed", {@code by} the breaker. */
        record BedBroken(String team, String by) implements Event {
        }

        /** A kill: {@code killer} is null when none (the void, a bomb, dying). */
        record Kill(String victim, String killer, String cause, boolean fin) implements Event {
        }

        record TeamOut(String team) implements Event {
        }

        record Upgrade(String player, String name) implements Event {
        }

        /** Something a player collected, from a pickup chat line (some forks announce generator pickups). */
        record Pickup(String player, String item) implements Event {
        }

        record GeneratorTier(String type, int tier) implements Event {
        }

        /** A trap went off: {@code trap} its name; {@code byPlayer}/{@code byTeam} null when the line doesn't say. */
        record Trap(String trap, String byPlayer, String byTeam) implements Event {
        }
    }

    /** A generator hologram: {@code tier} 0 and {@code seconds} -1 when its line was not found. */
    public record Hologram(String type, int tier, int seconds) {
    }

    private static String clean(String line) {
        if (line == null) return "";
        return SPACES.matcher(COLOURS.matcher(line).replaceAll("")).replaceAll(" ").trim();
    }

    public static TeamLine teamLine(String line) {
        Matcher m = TEAM.matcher(clean(line));
        if (!m.matches()) return null;
        String status = m.group(3);
        boolean yours = m.group(4) != null;
        if (status.equals("✓") || status.equals("✔") || status.equals("☑")) {
            return new TeamLine(m.group(1), m.group(2), Status.BED, -1, yours);
        }
        if (status.equals("✘") || status.equals("✖") || status.equals("✗") || status.equals("✕")
                || status.equals("☒")) {
            return new TeamLine(m.group(1), m.group(2), Status.OUT, 0, yours);
        }
        return new TeamLine(m.group(1), m.group(2), Status.NO_BED, Integer.parseInt(status), yours);
    }

    public static NextEvent nextEvent(String line) {
        Matcher m = NEXT_EVENT.matcher(clean(line));
        if (!m.matches()) return null;
        return new NextEvent(title(m.group(1)), Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3)));
    }

    /** Canonical casing for an event or generator name matched without regard to case. */
    private static String title(String s) {
        String low = s.toLowerCase(java.util.Locale.ROOT);
        if (low.startsWith("diamond")) return "Diamond" + s.substring(7).toUpperCase(java.util.Locale.ROOT);
        if (low.startsWith("emerald")) return "Emerald" + s.substring(7).toUpperCase(java.util.Locale.ROOT);
        if (low.equals("bed destruction")) return "Bed Destruction";
        if (low.equals("sudden death")) return "Sudden Death";
        if (low.equals("game end")) return "Game End";
        return s;
    }

    /**
     * Rewrites a chat line that starts with "You " (formatting codes allowed before it) to start with the player's
     * own name, so the parser credits their own purchases and pickups. Every other line is returned unchanged.
     */
    public static String selfLine(String line, String selfName) {
        if (line == null || selfName == null || selfName.isEmpty()) return line;
        int i = 0;
        while (i + 1 < line.length() && (line.charAt(i) == '\u00a7' || line.charAt(i) == '&')) i += 2;
        if (line.regionMatches(true, i, "You ", 0, 4)) {
            return line.substring(0, i) + selfName + line.substring(i + 3);
        }
        return line;
    }

    public static Event chat(String line, Set<String> knownNames) {
        String s = clean(line);
        if (s.isEmpty()) return null;
        Set<String> known = knownNames == null ? Set.of() : knownNames;
        Matcher m = BED_BROKEN.matcher(s);
        if (m.matches()) {
            String team = m.group(1);
            return new Event.BedBroken(team.equalsIgnoreCase("Your") ? null : team, m.group(2));
        }
        m = TEAM_OUT.matcher(s);
        if (m.matches()) return new Event.TeamOut(m.group(1));
        m = TRAP_BY.matcher(s);
        if (m.matches()) return new Event.Trap(m.group(1), m.group(2), m.group(3));
        m = TRAP.matcher(s);
        if (m.matches()) return new Event.Trap(m.group(1), null, null);
        m = GENERATOR.matcher(s);
        if (m.matches()) return new Event.GeneratorTier(title(m.group(1)), roman(m.group(2)));
        boolean fin = false;
        Matcher f = FINAL.matcher(s);
        if (f.find()) {
            fin = true;
            s = s.substring(0, f.start()).trim();
        }
        Event.Kill k = kill(s, known, fin);
        if (k != null) return k;
        m = PURCHASE.matcher(s);
        if (m.matches()) return new Event.Upgrade(resolveStart(m.group(1), known), m.group(2));
        m = PICKUP.matcher(s);
        if (m.matches()) {
            String player = knownStart(m.group(1), known);
            if (player != null) return new Event.Pickup(player, m.group(2));
        }
        return null;
    }

    private static Event.Kill kill(String s, Set<String> known, boolean fin) {
        String v = victim(s, known);
        Matcher m = K_BEDBUG.matcher(s);
        if (m.matches()) return new Event.Kill(v, m.group(2) + "'s BedBug", "bedbug", fin);
        m = K_GOLEM.matcher(s);
        if (m.matches()) return new Event.Kill(v, m.group(2) + "'s Iron Golem", "golem", fin);
        m = K_KNOCK.matcher(s);
        if (m.matches()) return new Event.Kill(v, resolveStart(m.group(2), known), "knock", fin);
        m = K_LOVE.matcher(s);
        if (m.matches()) return new Event.Kill(v, resolveStart(m.group(2), known), "love bomb", fin);
        m = K_FIREBALL.matcher(s);
        if (m.matches()) return new Event.Kill(v, resolveStart(m.group(2), known), "fireball", fin);
        m = K_PUSH.matcher(s);
        if (m.matches()) return new Event.Kill(v, resolveStart(m.group(2), known), "pushed", fin);
        m = K_SHOOT.matcher(s);
        if (m.matches()) return new Event.Kill(v, resolveStart(m.group(2), known), "shot", fin);
        m = K_KILLED.matcher(s);
        if (m.matches()) return new Event.Kill(v, resolveStart(m.group(2), known), "killed", fin);
        m = K_VOID.matcher(s);
        if (m.matches()) return new Event.Kill(v, null, "void", fin);
        m = K_BOMB.matcher(s);
        if (m.matches()) return new Event.Kill(v, null, "bomb", fin);
        m = K_DIED.matcher(s);
        if (m.matches()) return new Event.Kill(v, null, "died", fin);
        return null;
    }

    /** A part that is exactly a known player's name (any case), or null; pickup lines need a known name. */
    private static String knownStart(String part, Set<String> known) {
        String p = part.trim();
        String best = null;
        for (String n : known) {
            if (n == null || n.isEmpty()) continue;
            if (p.equalsIgnoreCase(n) && (best == null || n.length() > best.length())) best = n;
        }
        return best;
    }

    /** The victim: the longest known name the line starts with, else the line's first word. */
    private static String victim(String line, Set<String> known) {
        String best = null;
        for (String n : known) {
            if (n == null || n.isEmpty()) continue;
            if (line.startsWith(n + " ") && (best == null || n.length() > best.length())) best = n;
        }
        if (best != null) return best;
        int sp = line.indexOf(' ');
        return sp < 0 ? line : line.substring(0, sp);
    }

    /**
     * A name at the start of a text part: the longest known name it starts with as a whole name (followed by "'s", or
     * the whole part), else the part as the server gave it.
     */
    private static String resolveStart(String part, Set<String> known) {
        String p = part.trim();
        if (p.endsWith(".") || p.endsWith("!")) p = p.substring(0, p.length() - 1);
        String best = null;
        for (String n : known) {
            if (n == null || n.isEmpty()) continue;
            if ((p.equals(n) || p.startsWith(n + "'s")) && (best == null || n.length() > best.length())) best = n;
        }
        return best != null ? best : p;
    }

    public static Hologram hologram(List<String> lines) {
        String type = null;
        int tier = 0;
        int seconds = -1;
        for (String raw : lines) {
            String s = clean(raw);
            Matcher m = HOLO_SINGLE.matcher(s);
            if (m.matches()) {
                type = title(m.group(1));
                tier = roman(m.group(2));
                continue;
            }
            if (type == null && (s.equalsIgnoreCase("Diamond") || s.equalsIgnoreCase("Emerald"))) {
                type = title(s);
                continue;
            }
            m = HOLO_TIER.matcher(s);
            if (m.matches()) {
                tier = roman(m.group(1));
                continue;
            }
            m = HOLO_SPAWNS.matcher(s);
            if (m.matches()) seconds = Integer.parseInt(m.group(1));
        }
        return type == null ? null : new Hologram(type, tier, seconds);
    }

    private static int roman(String s) {
        if (s.matches("\\d")) return Integer.parseInt(s);
        return switch (s.toUpperCase(java.util.Locale.ROOT)) {
            case "I" -> 1;
            case "II" -> 2;
            case "III" -> 3;
            case "IV" -> 4;
            case "V" -> 5;
            default -> 0;
        };
    }
}
