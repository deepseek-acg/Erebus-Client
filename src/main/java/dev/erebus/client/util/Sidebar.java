package dev.erebus.client.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.numbers.FixedFormat;
import net.minecraft.network.chat.numbers.NumberFormat;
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
     * plugins keep the whole text and leave a made-up name as the entry, and with the text a server put in place of the
     * score (possible from 1.20.3 on; BedWars1058 sends a team's status there). A score that is a number is left out.
     */
    public static List<String> lines(Scoreboard board) {
        Objective sidebar = board.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (sidebar == null) return List.of();
        List<PlayerScoreEntry> entries = new ArrayList<>(board.listPlayerScores(sidebar));
        entries.removeIf(PlayerScoreEntry::isHidden);
        entries.sort(ORDER);
        List<String> out = new ArrayList<>(LINES);
        for (PlayerScoreEntry e : entries.subList(0, Math.min(LINES, entries.size()))) {
            String text = PlayerTeam.formatNameForTeam(board.getPlayersTeam(e.owner()), e.ownerName()).getString();
            out.add(withScore(text, scoreText(e, sidebar)));
        }
        return out;
    }

    /** The text the server wrote in place of an entry's score, or "" when the game shows a number or nothing there. */
    private static String scoreText(PlayerScoreEntry e, Objective sidebar) {
        // the entry's own format wins, as in PlayerScoreEntry.formatValue
        NumberFormat format = e.numberFormatOverride() != null ? e.numberFormatOverride() : sidebar.numberFormat();
        return format instanceof FixedFormat fixed ? fixed.value().getString() : "";
    }

    /** A line with its score text behind it, with a space between them: the game draws that at the far edge. */
    private static String withScore(String text, String score) {
        if (ChatFormatting.stripFormatting(score).isBlank()) return text;
        String shown = ChatFormatting.stripFormatting(text);
        return shown.isEmpty() || shown.endsWith(" ") ? text + score : text + " " + score;
    }
}
