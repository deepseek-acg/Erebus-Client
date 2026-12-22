package dev.erebus.client.module.misc.bedwars;

import java.util.List;
import java.util.Locale;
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
 * wordings (any phrase for what happened to a bed, "shot"/"shoot", "triggered"/"set off", "spawns"/"spawning", tier
 * as a number or a Roman numeral) and a few extra check marks are accepted, and patterns anchor on the stable parts of
 * each line. A line that fits none of the known shapes gives null: a server with another language file or heavily
 * edited texts is ignored, never guessed at.
 *
 * <p>Servers send what players type as system lines too, with the player's name in front. So a line about a player has
 * to be about exactly a known one, with nothing around the name but a rank in brackets, and none may stand in
 * front of a team's or a trap's name.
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
    /** What was done to the bed is any phrase: "deep fried" and "iced" by default, and the server owner's to change. */
    private static final Pattern BED_BROKEN = Pattern.compile(
            "(?i)^(?:BED DESTRUCTION\\s*>\\s+)?(\\S+)\\s+bed was .+ by (.+?)!?$");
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
    /** Tags in brackets with nothing between them. Not {@code <..>}: chat puts a sender's name in those. */
    private static final Pattern TAGS = Pattern.compile(
            "(?:\\s*(?:\\[[^\\[\\](){}]+]|\\([^\\[\\](){}]+\\)|\\{[^\\[\\](){}]+}))*\\s*");
    private static final Pattern TAG_BREAK = Pattern.compile("[\\[\\](){}]");
    /** Tags that chat formats put in front of what a player types. */
    private static final Set<String> CHANNELS = Set.of("shout", "spectator", "spec", "team", "all", "global", "party",
            "guild", "lobby", "dead");
    private static final Pattern FINAL = Pattern.compile("(?i)\\s+FINAL KILL!?\\s*$");
    /** The death lines, first match wins: a pet's line would otherwise pass for one of a player called "Red's". */
    private static final List<DeathLine> DEATHS = List.of(
            new DeathLine("bedbug", "was killed by (.+?)'s BedBug", "'s BedBug"),
            new DeathLine("golem", "was killed by (.+?)'s Iron Golem", "'s Iron Golem"),
            new DeathLine("knock", "was knocked into the void by (.+?)"),
            new DeathLine("love bomb", "was hit off by a love bomb from (.+?)"),
            new DeathLine("fireball", "was fireballed by (.+?)"),
            new DeathLine("pushed", "was pushed by (.+?)"),
            new DeathLine("shot", "was (?:shoot|shot) by (.+?)"),
            new DeathLine("disconnected", "disconnected while fighting with (.+?)"),
            new DeathLine("killed", "was (?:killed|slain|defeated) by (.+?)"),
            new DeathLine("void", "(?:fell into the void|fell to their death)"),
            new DeathLine("bomb", "was hit off by a bomb"),
            new DeathLine("died", "died"));
    private static final Pattern HOLO_SINGLE = Pattern.compile("(?i)^(Diamond|Emerald)\\s+(I{1,3}|IV|V)$");
    private static final Pattern HOLO_TIER = Pattern.compile("(?i)^(?:Tier\\s+)?(I{1,3}|IV|V)$");
    private static final Pattern HOLO_SPAWNS = Pattern.compile(
            "(?i)^(?:Spawns|Spawning)\\s+in\\s+(\\d+)\\s*(?:seconds?|s)$");

    private BedwarsTexts() {
    }

    /** One way to die: its cause, the whole line with the victim first, and the pet its killer sent, if any. */
    private record DeathLine(String cause, Pattern text, String pet) {
        DeathLine(String cause, String text) {
            this(cause, text, null);
        }

        DeathLine(String cause, String text, String pet) {
            this(cause, Pattern.compile("(?i)^(.+?) " + text + "[.!]?$"), pet);
        }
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

    /**
     * A chat event. Kill causes: killed, void, knock, pushed, love bomb, fireball, bomb, shot, bedbug, golem,
     * disconnected, died.
     */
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
        String low = s.toLowerCase(Locale.ROOT);
        if (low.startsWith("diamond")) return "Diamond" + s.substring(7).toUpperCase(Locale.ROOT);
        if (low.startsWith("emerald")) return "Emerald" + s.substring(7).toUpperCase(Locale.ROOT);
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

    /**
     * The event a chat line tells of, or null. {@code knownNames} are the players there are; a team's name is given as
     * the line has it, and whether there is such a team is for the caller to check.
     */
    public static Event chat(String line, Set<String> knownNames) {
        return chat(line, knownNames, Set.of());
    }

    /** The same with the names of the teams in the match, which stand in front of what players type. */
    public static Event chat(String line, Set<String> knownNames, Set<String> teams) {
        String s = clean(line);
        if (s.isEmpty()) return null;
        Set<String> known = knownNames == null ? Set.of() : knownNames;
        Matcher m = BED_BROKEN.matcher(s);
        if (m.matches()) {
            String team = m.group(1);
            // "Nick: bed was gone by now": the sender may be a nickname that is not in the tab list
            if (typed(team, known) || team.endsWith(":")) return null;
            return new Event.BedBroken(team.equalsIgnoreCase("Your") ? null : team, resolve(m.group(2), known));
        }
        m = TEAM_OUT.matcher(s);
        if (m.matches()) return typed(m.group(1), known) ? null : new Event.TeamOut(m.group(1));
        m = TRAP_BY.matcher(s);
        if (m.matches()) {
            String player = nameIn(m.group(2), known);
            return player == null || typed(m.group(1), known) ? null
                    : new Event.Trap(m.group(1), player, m.group(3));
        }
        m = TRAP.matcher(s);
        if (m.matches()) return typed(m.group(1), known) ? null : new Event.Trap(m.group(1), null, null);
        m = GENERATOR.matcher(s);
        if (m.matches()) return new Event.GeneratorTier(title(m.group(1)), roman(m.group(2)));
        boolean fin = false;
        Matcher f = FINAL.matcher(s);
        if (f.find()) {
            fin = true;
            s = s.substring(0, f.start()).trim();
        }
        Event.Kill k = kill(s, known, teams, fin);
        if (k != null) return k;
        m = PURCHASE.matcher(s);
        if (m.matches()) {
            String player = ranked(m.group(1), known, teams);
            return player == null ? null : new Event.Upgrade(player, m.group(2));
        }
        m = PICKUP.matcher(s);
        if (m.matches()) {
            String player = ranked(m.group(1), known, teams);
            if (player != null) return new Event.Pickup(player, m.group(2));
        }
        return null;
    }

    private static Event.Kill kill(String s, Set<String> known, Set<String> teams, boolean fin) {
        for (DeathLine line : DEATHS) {
            Matcher m = line.text().matcher(s);
            if (!m.matches()) continue;
            String victim = ranked(m.group(1), known, teams);
            if (victim == null) return null;
            String killer = m.groupCount() < 2 ? null
                    : line.pet() != null ? m.group(2) + line.pet() : resolve(m.group(2), known);
            return new Event.Kill(victim, killer, line.cause(), fin);
        }
        return null;
    }

    /** A part that is exactly a known player's name (any case), else null: "[1] Steve: he" is nobody. */
    private static String knownName(String part, Set<String> known) {
        String p = part.trim();
        for (String n : known) {
            if (n != null && !n.isEmpty() && p.equalsIgnoreCase(n)) return n;
        }
        return null;
    }

    /**
     * The known player a part names when only ranks in brackets stand around the name ("[VIP] Steve", "Steve [VIP]"),
     * else null. A rank plugin puts those in the display names that the plugin's lines use. Chat formats have tags in
     * front too, so a level (anything with a digit), a channel or a team as a tag means that a player typed the line.
     */
    private static String ranked(String part, Set<String> known, Set<String> teams) {
        String exact = knownName(part, known);
        if (exact != null) return exact;
        String name = nameIn(part, known);
        if (name == null) return null;
        int at = standing(part, name);
        for (String around : List.of(part.substring(0, at), part.substring(at + name.length()))) {
            if (!TAGS.matcher(around).matches() || nameIn(around, known) != null) return null;
            for (String tag : TAG_BREAK.split(around)) {
                if (ofChat(tag, teams)) return null;
            }
        }
        return name;
    }

    /** Whether a tag is one that chat formats write: a level, a channel, a team or who whispers to whom. */
    private static boolean ofChat(String tag, Set<String> teams) {
        if (tag.contains("->")) return true;
        if (tag.chars().anyMatch(Character::isDigit)) return true;
        String t = tag.trim();
        if (CHANNELS.contains(t.toLowerCase(Locale.ROOT)) || TeamColors.of(t) != TeamColors.UNKNOWN) return true;
        return teams.stream().anyMatch(t::equalsIgnoreCase);
    }

    /** The longest known name standing on its own in a text part ("[VIP] Sam", "Sam's", not "Sam2"), or null. */
    private static String nameIn(String part, Set<String> known) {
        String best = null;
        for (String n : known) {
            if (n == null || n.isEmpty() || best != null && n.length() <= best.length()) continue;
            if (standing(part, n) >= 0) best = n;
        }
        return best;
    }

    /** Where a name first stands on its own in a text part, not as a piece of a longer one, or -1. */
    private static int standing(String part, String name) {
        for (int at = part.indexOf(name); at >= 0; at = part.indexOf(name, at + 1)) {
            int end = at + name.length();
            if ((at == 0 || !inName(part.charAt(at - 1))) && (end == part.length() || !inName(part.charAt(end)))) {
                return at;
            }
        }
        return -1;
    }

    /** Whether a known player stands beside the team or trap a line names: then it is something they typed. */
    private static boolean typed(String part, Set<String> known) {
        String name = nameIn(part, known);
        return name != null && !name.equals(part); // a player may be called just like a team
    }

    private static boolean inName(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    /** Who a text part names: the known player in it, else the part as the server gave it. */
    private static String resolve(String part, Set<String> known) {
        String name = nameIn(part, known);
        if (name != null) return name;
        String p = part.trim();
        return p.endsWith(".") || p.endsWith("!") ? p.substring(0, p.length() - 1) : p;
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

    /** A tier as a digit or a Roman numeral up to V, 0 when it is neither. */
    static int roman(String s) {
        if (s.matches("\\d")) return Integer.parseInt(s);
        return switch (s.toUpperCase(Locale.ROOT)) {
            case "I" -> 1;
            case "II" -> 2;
            case "III" -> 3;
            case "IV" -> 4;
            case "V" -> 5;
            default -> 0;
        };
    }
}
