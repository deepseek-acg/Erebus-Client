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
        entries.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed());
        List<String> out = new ArrayList<>(entries.size());
        for (PlayerScoreEntry e : entries) {
            out.add(PlayerTeam.formatNameForTeam(board.getPlayersTeam(e.owner()), e.ownerName()).getString());
        }
        return out;
    }
}
