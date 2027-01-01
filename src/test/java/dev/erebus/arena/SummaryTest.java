package dev.erebus.arena;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the report at the end of a run. */
class SummaryTest {
    /** A report on matches in which A dealt this much more than it took. */
    private static String report(float... more) {
        List<String> lines = new ArrayList<>();
        for (float each : more) {
            var a = new MatchResult.Side(40 + each, 40, 0, 0, 60, 50, 90);
            var b = new MatchResult.Side(40, 40 + each, 0, 0, 60, 50, 90);
            lines.add(new MatchResult(lines.size(), "feet", "walk", "a", "death", true, true, 400, a, b, 2).toJson());
        }
        return Summary.of(lines);
    }

    @Test
    void damageDifferenceComesWithARange() {
        String report = report(10, 0, -4, 6);
        assertTrue(report.contains("Dealt minus taken, A: +3.0 a match (-3.1 to +9.1)\n"), report);
    }

    @Test
    void oneMatchHasNoRange() {
        String report = report(-4);
        assertTrue(report.contains("Dealt minus taken, A: -4.0 a match (one match has no range)\n"), report);
    }
}
