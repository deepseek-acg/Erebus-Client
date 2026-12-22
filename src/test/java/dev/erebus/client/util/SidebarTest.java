package dev.erebus.client.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.chat.numbers.FixedFormat;
import net.minecraft.network.chat.numbers.NumberFormat;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreAccess;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SidebarTest {
    /** A styled number format reaches the game's registries, which only open once the game is set up. */
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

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

    /** A line with its text in the prefix, in the entry's own name or in its display name, always scored 12. */
    private enum Place { PREFIX, NAME, DISPLAY }

    /** What a sidebar of one line gives: {@code own} is the entry's number format, {@code all} the objective's. */
    private static String line(Place place, String text, NumberFormat own, NumberFormat all) {
        Scoreboard board = new Scoreboard();
        Objective o = sidebar(board);
        o.setNumberFormat(all);
        String entry = place == Place.NAME ? text : "\u00a7a";
        ScoreAccess score = board.getOrCreatePlayerScore(ScoreHolder.forNameOnly(entry), o);
        score.set(12);
        score.numberFormatOverride(own);
        if (place == Place.DISPLAY) score.display(Component.literal(text));
        if (place == Place.PREFIX) {
            PlayerTeam team = board.addPlayerTeam("line");
            team.setPlayerPrefix(Component.literal(text));
            board.addPlayerToTeam(entry, team);
        }
        List<String> lines = Sidebar.lines(board);
        assertEquals(1, lines.size());
        // the made-up entry behind a prefix is colour codes only
        return lines.get(0).replaceAll("\u00a7.", "");
    }

    private static NumberFormat fixed(String text) {
        return new FixedFormat(Component.literal(text));
    }

    @Test
    void aTextInPlaceOfTheScoreBelongsToTheLine() {
        NumberFormat tick = fixed("\u00a7a\u00a7l\u2713");
        for (Place place : Place.values()) {
            // as BedWars1058 sends a team line from 1.20.3 on
            assertEquals("R Red: \u2713", line(place, "\u00a7cR\u00a7f Red: ", tick, null), place.name());
            assertEquals("R Red: \u2713", line(place, "\u00a7cR\u00a7f Red: ", null, tick), place.name());
            assertEquals("R Red: \u2713", line(place, "\u00a7cR\u00a7f Red: ", tick, fixed("no")), place.name());
            // drawn at the far edge of the sidebar, so apart from the text
            assertEquals("R Red: \u2713", line(place, "\u00a7cR\u00a7f Red:", tick, null), place.name());
            // its other lines have an empty text there
            assertEquals("Map: Lighthouse", line(place, "Map: Lighthouse", fixed(""), null), place.name());
            assertEquals("Map: Lighthouse", line(place, "Map: Lighthouse", fixed("\u00a7r"), null), place.name());
        }
    }

    @Test
    void aNumberIsNoPartOfTheLine() {
        NumberFormat styled = new StyledFormat(Style.EMPTY.withColor(ChatFormatting.RED));
        NumberFormat[] numbers = {null, styled, BlankFormat.INSTANCE};
        for (Place place : Place.values()) {
            for (NumberFormat own : numbers) {
                for (NumberFormat all : numbers) {
                    assertEquals("Red: \u2713", line(place, "Red: \u2713", own, all), place + " " + own + " " + all);
                }
                // the entry's own format counts before the objective's
                if (own != null) assertEquals("Red: \u2713", line(place, "Red: \u2713", own, fixed("no")));
            }
        }
    }
}
