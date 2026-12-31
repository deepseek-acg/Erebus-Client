package dev.erebus.arena;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TallyTest {
    private static final MatchResult.Side SIDE = new MatchResult.Side(10, 10, 1, 1, 60, 40, 90);

    private static MatchResult match(String winner, boolean aOnFirst, boolean aWest, int ticks) {
        return new MatchResult(0, "x", "y", winner, winner.equals("draw") ? "time" : "death", aOnFirst, aWest, ticks,
                SIDE, SIDE, 5);
    }

    @Test
    void intervals() {
        assertArrayEquals(new double[]{0.4314, 0.5686}, Tally.wilson(100, 200), 1e-4);
        assertArrayEquals(new double[]{0.5308, 0.6654}, Tally.wilson(120, 200), 1e-4);
        assertArrayEquals(new double[]{0, 1}, Tally.wilson(0, 0), 0);
    }

    @Test
    void drawsAreLeftOutOfTheShare() {
        List<MatchResult> all = new ArrayList<>();
        for (int i = 0; i < 6; i++) all.add(match("a", true, true, 100));
        for (int i = 0; i < 2; i++) all.add(match("b", true, true, 100));
        for (int i = 0; i < 2; i++) all.add(match("draw", true, true, 100));
        Tally t = Tally.of(all);
        assertEquals(6, t.aWins());
        assertEquals(2, t.bWins());
        assertEquals(2, t.draws());
        assertEquals(8, t.decided());
    }

    @Test
    void firstAndWestWinsFollowTheSwap() {
        // a wins from the second client on the east side: neither the first client nor the west side won
        Tally t = Tally.of(List.of(match("a", false, false, 1), match("b", false, true, 1), match("a", true, true, 1)));
        assertEquals(2, t.firstWins());
        assertEquals(1, t.westWins());
    }

    @Test
    void medianLength() {
        assertEquals(300, Tally.of(List.of(match("a", true, true, 900), match("a", true, true, 100),
                match("a", true, true, 300))).medianTicks());
        assertEquals(0, Tally.of(List.of()).medianTicks());
    }

    @Test
    void aCutOffLastLineIsSkipped() {
        String good = match("a", true, true, 100).toJson();
        String text = Summary.of(List.of(good, good.substring(0, 40)));
        assertTrue(text.startsWith("1 matches"), text);
        assertTrue(text.contains("1 line could not be read"), text);
    }
}
