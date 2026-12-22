package dev.erebus.client.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/** The scoreboard at the right edge of the screen, as text. */
public final class Sidebar {
    /** As {@code Gui} has them: at most 15 lines, the highest score first and equal ones by name. */
    private static final int LINES = 15;
    private static final Comparator<PlayerScoreEntry> ORDER = Comparator.comparingInt(PlayerScoreEntry::value)
            .reversed().thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);

    private Sidebar() {
    }

    /**
     * Its lines from top to bottom, empty when there is none. Each is what the game draws
     * ({@code Gui.displayScoreboardSidebar}): with the prefix and suffix of the entry's scoreboard team, where many
     * plugins keep the whole text and leave a made-up name as the entry.
     */
    public static List<String> lines(Scoreboard board) {
        Objective sidebar = board.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (sidebar == null) return List.of();
        List<PlayerScoreEntry> entries = new ArrayList<>(board.listPlayerScores(sidebar));
        entries.removeIf(PlayerScoreEntry::isHidden);
        entries.sort(ORDER);
        List<String> out = new ArrayList<>(LINES);
        for (PlayerScoreEntry e : entries.subList(0, Math.min(LINES, entries.size()))) {
            out.add(PlayerTeam.formatNameForTeam(board.getPlayersTeam(e.owner()), e.ownerName()).getString());
        }
        return out;
    }
}
