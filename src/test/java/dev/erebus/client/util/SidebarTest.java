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
    @Test
    void aLineKeptInATeamIsReadWhole() {
        Scoreboard board = new Scoreboard();
        assertEquals(List.of(), Sidebar.lines(board));
        Objective o = board.addObjective("bw", ObjectiveCriteria.DUMMY, Component.literal("BED WARS"),
                ObjectiveCriteria.RenderType.INTEGER, false, null);
        board.setDisplayObjective(DisplaySlot.SIDEBAR, o);
        board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("B Blue: 2"), o).set(3);
        board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("\u00a7a"), o).set(7);
        PlayerTeam line = board.addPlayerTeam("line7");
        line.setPlayerPrefix(Component.literal("R Red: "));
        line.setPlayerSuffix(Component.literal("\u2713"));
        board.addPlayerToTeam("\u00a7a", line);
        assertEquals(List.of("R Red: \u00a7a\u2713", "B Blue: 2"), Sidebar.lines(board));
    }
}
