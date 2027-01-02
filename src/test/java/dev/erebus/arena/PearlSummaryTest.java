package dev.erebus.arena;

import dev.erebus.arena.PearlSummary.Line;
import dev.erebus.arena.PearlSummary.Row;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: what the report says about the pearls of a run. */
class PearlSummaryTest {
    private static Line by(String side, String fighter, Row pearl) {
        return new Line(0, side, fighter, true, pearl);
    }

    private static Line landed(Row pearl) {
        return by("a", "pearl", pearl);
    }

    private static Line lost(String why) {
        return new Line(0, "a", "pearl", false, new Row(why, 0, 0, "", 0, 0, 0));
    }

    private static String report(int matches, Line... lines) {
        return PearlSummary.report(Stream.of(lines).map(Line::toJson).toList(), matches);
    }

    @Test
    void oneLineAReason() {
        String report = report(2, landed(new Row("shield", 2, 0.2, "block", 3.4f, 1, 6)),
                landed(new Row("down", 1, 0.1, "block", 2, 5, 3)),
                landed(new Row("shield", 2, 0.4, "block", 2.4f, 3, 2)));
        assertEquals("""
                Pearls of A, pearl:
                down: 0.5 a match, cost 2.0, then dealt 3.0 and took 5.0
                  within 1 block of the plan: 1 of 1
                shield: 1.0 a match, cost 2.9, then dealt 4.0 and took 2.0
                  within 1 block of the plan: 2 of 2
                """, report);
    }

    @Test
    void brokenPearlsOfOneReasonShowInItsOwnLine() {
        String report = report(2, landed(new Row("down", 3, 0.1, "block", 3, 1, 1)),
                landed(new Row("down", 1, 2.5, "opponent", 0, 1, 1)),
                landed(new Row("down", 1, 3.3, "opponent", 0, 1, 1)),
                landed(new Row("down", 2, 1.4, "block", 0, 1, 1)),
                landed(new Row("shield", 2, 1, "opponent", 3, 1, 1)));
        assertTrue(report.contains("took 1.0\n  within 1 block of the plan: 1 of 4, the others up to 3.3 off and "
                + "stopped by: block 1, opponent 2\nshield: "), report);
        assertTrue(report.endsWith("  within 1 block of the plan: 1 of 1\n"), report);
    }

    @Test
    void pearlsNobodyAnnouncedAreCountedApart() {
        Line silent = landed(new Row(null, 2, 0, "block", 3, 1, 1));
        String report = report(1, landed(new Row("down", 1, 0, "block", 3, 1, 1)), silent, silent);
        assertTrue(report.contains("down: 1.0 a match"), report);
        assertTrue(report.endsWith("never announced, so for no known reason: 2\n"), report);
        assertEquals("Pearls of A, pearl:\nnever announced, so for no known reason: 1\n", report(1, silent));
    }

    @Test
    void aRowSurvivesJson() {
        Line line = landed(new Row("close", 7, 0.25, "block", 3.4f, 1.5f, 2));
        assertEquals(line, Line.fromJson(line.toJson()));
    }

    @Test
    void aPearlThatNeverLandedCountsAsThrownButNotInTheMeans() {
        String report = report(1, landed(new Row("close", 7, 1.5, "block", 3, 2, 4)), lost("close"), lost("down"));
        assertTrue(report.contains("close: 2.0 a match, cost 3.0, then dealt 4.0 and took 2.0, 1 never landed\n"),
                report);
        assertTrue(report.contains("down: 1.0 a match, 1 never landed\n"), report);
        assertTrue(report.contains("  within 1 block of the plan: 0 of 1, the others up to 1.5 off and stopped by: "
                + "block 1\n"), report);
    }

    @Test
    void withAPearlFighterOnBothSidesEachHasItsOwnLines() {
        Row pearl = new Row("down", 1, 0, "block", 3, 0, 0);
        String report = report(1, by("b", "pearl-down", pearl), by("a", "pearl-down", pearl),
                by("b", "pearl-down", pearl));
        assertTrue(report.contains("Pearls of A, pearl-down:\ndown: 1.0 a match"), report);
        assertTrue(report.contains("Pearls of B, pearl-down:\ndown: 2.0 a match"), report);
        assertTrue(report.indexOf("of A") < report.indexOf("of B"), report);
    }

    @Test
    void nobodyThrewAndThereIsNothingToSay() {
        assertEquals("", report(3));
    }

    @Test
    void aCutOffLineIsSkipped() {
        String whole = landed(new Row("down", 1, 0, "block", 3, 0, 0)).toJson();
        String report = PearlSummary.report(List.of(whole, whole.substring(0, 20)), 1);
        assertTrue(report.contains("down: 1.0 a match"), report);
        assertTrue(report.contains("1 line could not be read"), report);
        assertFalse(report.contains("2.0 a match"), report);
    }
}
