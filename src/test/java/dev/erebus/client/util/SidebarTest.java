package dev.erebus.client.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.junit.jupiter.api.Test;

class SidebarTest {
    private static Objective sidebar(Scoreboard board) {
        Objective o = board.addObjective("bw", ObjectiveCriteria.DUMMY, Component.literal("BED WARS"),
                ObjectiveCriteria.RenderType.INTEGER, false, null);
        board.setDisplayObjective(DisplaySlot.SIDEBAR, o);
        return o;
    }

    @Test
    void onlyTheLinesTheGameDrawsAreGiven() {
        Scoreboard board = new Scoreboard();
        Objective o = sidebar(board);
        for (String name : new String[]{"b", "C", "a", "#hidden"}) {
            board.getOrCreatePlayerScore(ScoreHolder.forNameOnly(name), o).set(50);
        }
        assertEquals(List.of("a", "b", "C"), Sidebar.lines(board));
        for (int i = 0; i < 20; i++) board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("line" + i), o).set(i);
        assertEquals(15, Sidebar.lines(board).size());
        assertEquals("line8", Sidebar.lines(board).get(14));
    }

    @Test
    void aLineKeptInATeamIsReadWhole() {
        Scoreboard board = new Scoreboard();
        assertEquals(List.of(), Sidebar.lines(board));
        Objective o = sidebar(board);
        board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("B Blue: 2"), o).set(3);
        board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("\u00a7a"), o).set(7);
        PlayerTeam line = board.addPlayerTeam("line7");
        line.setPlayerPrefix(Component.literal("R Red: "));
        line.setPlayerSuffix(Component.literal("\u2713"));
        board.addPlayerToTeam("\u00a7a", line);
        assertEquals(List.of("R Red: \u00a7a\u2713", "B Blue: 2"), Sidebar.lines(board));
    }
}
