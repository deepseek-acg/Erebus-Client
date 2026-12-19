package dev.erebus.client.module.misc.bedwars;

import java.util.Collection;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Small pure helpers that turn what the client sees into team names: the first word of a tab-list team prefix, and
 * the team a bed block belongs to by its colour {@code RED_BED} → the team called "Red"; a colour no team is named
 * after stays unassigned instead of being guessed.
 */
public final class IntelFeed {
    private static final Pattern COLOURS = Pattern.compile("[&§][0-9a-fk-orA-FK-OR]");
    private static final Pattern EDGE = Pattern.compile("^[^A-Za-z0-9_]+|[^A-Za-z0-9_]+$");
    /** BedWars bed colours that differ from the team name they belong to. */
    private static final Map<String, String> ALIAS = Map.of("light_blue", "aqua", "cyan", "aqua", "lime", "green",
            "silver", "gray");

    private IntelFeed() {
    }

    /** The first word of a tab prefix with colour codes stripped, or null when there is none. */
    public static String teamOf(String tabPrefix) {
        if (tabPrefix == null) return null;
        String s = COLOURS.matcher(tabPrefix).replaceAll("").trim();
        if (s.isEmpty()) return null;
        int sp = s.indexOf(' ');
        String word = EDGE.matcher(sp < 0 ? s : s.substring(0, sp)).replaceAll("");
        return word.isEmpty() ? null : word;
    }

    /**
     * The team whose name a bed block's colour matches: {@code minecraft:red_bed} → the team named "Red" (any case),
     * with a few bed colours that differ from the team name (light blue for Aqua, lime for Green, silver for Gray).
     * Null when no team is named after the colour, or the id is not a bed.
     */
    public static String bedTeam(String blockId, Collection<String> teamNames) {
        if (blockId == null || teamNames == null) return null;
        int colon = blockId.indexOf(':');
        String path = colon < 0 ? blockId : blockId.substring(colon + 1);
        if (!path.endsWith("_bed")) return null;
        String colour = path.substring(0, path.length() - 4);
        String alias = ALIAS.get(colour);
        for (String name : teamNames) {
            if (name == null) continue;
            if (name.equalsIgnoreCase(colour) || (alias != null && name.equalsIgnoreCase(alias))) return name;
        }
        return null;
    }
}
