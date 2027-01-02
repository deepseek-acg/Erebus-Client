package dev.erebus.arena;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the report at the end of a run. */
class SummaryTest {
    /** A report on matches in which B lost this much more than A, and both hurt themselves for 7. */
    private static String report(float... more) {
        List<String> lines = new ArrayList<>();
        for (float each : more) {
            var a = new MatchResult.Side(40 + each, 47, 7, 0, 60, 50, 90);
            var b = new MatchResult.Side(40, 47 + each, 7, 0, 60, 50, 90);
            lines.add(new MatchResult(lines.size(), "feet", "walk", "a", "death", true, true, 400, a, b, 2).toJson());
        }
        return Summary.of(lines);
    }

    /** What a fighter does to itself must not make two equal ones look worse than each other. */
    @Test
    void equalFightersAreEvenWhateverTheyDoToThemselves() {
        String report = report(0, 0);
        assertTrue(report.contains("Lost by B minus lost by A: +0.0 a match (+0.0 to +0.0)\n"), report);
    }

    /** A blew itself up for 5 and hit for nothing: that puts it 5 behind. */
    @Test
    void yourOwnBlastCountsAgainstYou() {
        var a = new MatchResult.Side(0, 5, 5, 0, 60, 50, 90);
        var b = new MatchResult.Side(0, 0, 0, 0, 60, 50, 90);
        String report = Summary.of(List.of(
                new MatchResult(0, "feet", "walk", "b", "death", true, true, 400, a, b, 2).toJson()));
        assertTrue(report.contains("Lost by B minus lost by A: -5.0 a match"), report);
    }

    @Test
    void damageDifferenceComesWithARange() {
        String report = report(10, 0, -4, 6);
        assertTrue(report.contains("Lost by B minus lost by A: +3.0 a match (-3.1 to +9.1)\n"), report);
    }

    @Test
    void oneMatchHasNoRange() {
        String report = report(-4);
        assertTrue(report.contains("Lost by B minus lost by A: -4.0 a match (one match has no range)\n"), report);
    }
}
