package dev.erebus.client.module.combat.teams;

import java.util.Collection;
import java.util.List;

/**
 * Who counts as a teammate, from what two players wear. Pure, so the rules can be tested without a game.
 *
 * <p>On servers without scoreboard teams, such as 6b6t, teams mark themselves with armor: a shared dye on leather
 * armor (any piece), or a whole set trimmed alike. Leather comes first: when both players wear dyed leather, the dye
 * alone decides, so a matching trimmed set never overrides a different color. The trim rule is only asked when one of
 * the two wears no dyed leather.
 */
public final class TeamMath {
    private TeamMath() {
    }

    /** Why a player was judged a teammate, or {@link #NONE} when they were not. */
    public enum Reason {
        NONE(null), SCOREBOARD("on your scoreboard team"), LEATHER("same leather color"), TRIMS("same armor trims");

        /** A short phrase for messages, or null for NONE. */
        public final String text;

        Reason(String text) {
            this.text = text;
        }
    }

    /**
     * The verdict for one player.
     *
     * @param scoreboard whether the game's scoreboard puts them on your team
     * @param mine       the dye colors (RGB) on your leather armor pieces; empty when you wear no dyed leather
     * @param theirs     the same for them
     * @param myTrim     your trim set key ({@link #trimSet}), or null when your armor is not one trimmed set
     * @param theirTrim  the same for them
     */
    public static Reason decide(boolean useScoreboard, boolean useLeather, boolean useTrims, boolean scoreboard,
                                Collection<Integer> mine, Collection<Integer> theirs, String myTrim, String theirTrim) {
        if (useScoreboard && scoreboard) return Reason.SCOREBOARD;
        if (useLeather && !mine.isEmpty() && !theirs.isEmpty()) {
            // both wear dyed leather: the dye is the team mark, and a different one means a different team
            for (Integer c : theirs) {
                if (mine.contains(c)) return Reason.LEATHER;
            }
            return Reason.NONE;
        }
        if (useTrims && myTrim != null && myTrim.equals(theirTrim)) return Reason.TRIMS;
        return Reason.NONE;
    }

    /**
     * The key of a full trimmed set, or null when it is not one: all four armor slots worn, each trimmed, all with the
     * same pattern and material. Each entry is one slot's trim key (pattern and material), or null when that slot is
     * empty or untrimmed.
     */
    public static String trimSet(List<String> slots) {
        if (slots.size() != 4) return null;
        String first = slots.get(0);
        if (first == null) return null;
        for (String s : slots) {
            if (!first.equals(s)) return null;
        }
        return first;
    }
}
