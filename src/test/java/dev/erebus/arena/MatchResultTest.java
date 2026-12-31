package dev.erebus.arena;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MatchResultTest {
    @Test
    void aResultSurvivesJson() {
        var a = new MatchResult.Side(41.5f, 30.25f, 6, 2, 88, 61, 92);
        var b = new MatchResult.Side(24.25f, 41.5f, 0, 3, 90, 60, 91);
        var r = new MatchResult(12, "walk", "still", "a", "death", true, false, 814, a, b, 9.5);
        String line = r.toJson();
        assertFalse(line.contains("\n"));
        assertEquals(r, MatchResult.fromJson(line));
    }
}
