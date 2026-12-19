package dev.erebus.client.module.misc.bedwars;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Small pure helpers that turn what the client sees into team names: the first word of a tab-list team prefix, and
 * the team a bed block belongs to by its colour {@code RED_BED} → the team called "Red". Both sides are normalised
 * through the same table, so bed colours and team names that differ only by the usual BedWars aliases (light blue /
 * aqua / cyan, lime / green, silver / grey / gray) still meet; a colour no team matches stays unassigned instead of
 * being guessed.
 */
public final class IntelFeed {
    private static final Pattern COLOURS = Pattern.compile("[&§][0-9a-fk-orA-FK-OR]");
    private static final Pattern EDGE = Pattern.compile("^[^A-Za-z0-9_]+|[^A-Za-z0-9_]+$");
    /** Colour and team names that mean the same team, mapped to one key (lower case). */
    private static final Map<String, String> ALIAS = Map.of("light_blue", "aqua", "lightblue", "aqua", "cyan", "aqua",
            "lime", "green", "silver", "gray", "grey", "gray");

    private IntelFeed() {
    }

    private static String norm(String name) {
        String s = name.toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        return ALIAS.getOrDefault(s, s);
    }

    /** The first word of a tab prefix with colour codes stripped, or null when there is none. */
    public static String teamOf(String tabPrefix) {
        if (tabPrefix == null) return null;
        String s = COLOURS.matcher(tabPrefix).replaceAll("").trim();
        if (s.isEmpty()) return null;
        for (String part : s.split("\\s+")) {
            String word = EDGE.matcher(part).replaceAll("");
            if (!word.isEmpty()) return word;
        }
        return null;
    }

    /**
     * The team whose name a bed block's colour matches: {@code minecraft:red_bed} → the team named "Red" (any case),
     * with the BedWars aliases on both sides (light blue for Aqua, lime for Green, silver or grey for Gray). Null when
     * no team is named after the colour, or the id is not a bed.
     */
    public static String bedTeam(String blockId, Collection<String> teamNames) {
        if (blockId == null || teamNames == null) return null;
        int colon = blockId.indexOf(':');
        String path = colon < 0 ? blockId : blockId.substring(colon + 1);
        if (!path.endsWith("_bed")) return null;
        String colour = norm(path.substring(0, path.length() - 4));
        for (String name : teamNames) {
            if (name == null) continue;
            if (norm(name).equals(colour)) return name;
        }
        return null;
    }
}
