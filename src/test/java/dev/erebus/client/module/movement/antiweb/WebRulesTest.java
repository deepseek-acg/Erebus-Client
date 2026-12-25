package dev.erebus.client.module.movement.antiweb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.movement.antiweb.WaterFlow.Cell;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WebRulesTest {
    private static final Cell FEET = new Cell(0, 0, 0), HEAD = new Cell(0, 1, 0);
    private static final List<Cell> BOTH = List.of(FEET, HEAD);

    @Test
    void waterThatReachesNoWebIsNoWayOut() {
        assertEquals(Double.MAX_VALUE, WebRules.waterCost(BOTH, Map.of(new Cell(3, 0, 0), 5), 0));
    }

    @Test
    void theLastWebCounts() {
        assertEquals(10, WebRules.waterCost(BOTH, Map.of(HEAD, 5, FEET, 10), 0), 1e-9);
    }

    @Test
    void breakingEveryWebBeatsBreakingOneSooner() {
        double all = WebRules.waterCost(BOTH, Map.of(HEAD, 15, FEET, 25), 180);
        double one = WebRules.waterCost(BOTH, Map.of(FEET, 5), 0);
        assertTrue(all < one);
        assertTrue(one < Double.MAX_VALUE);
    }

    @Test
    void aSmallerTurnWinsBetweenEquallyFastPlaces() {
        Map<Cell, Integer> reached = Map.of(HEAD, 5, FEET, 10);
        assertTrue(WebRules.waterCost(BOTH, reached, 20) < WebRules.waterCost(BOTH, reached, 120));
    }

    @Test
    void aPearlThatLandsBesideYouIsWorthNothing() {
        assertEquals(Double.NEGATIVE_INFINITY, WebRules.pearlWorth(20, WebRules.MIN_AWAY - 0.1, 5, 0));
    }

    @Test
    void aPearlGoesAwayFromTheEnemyButNotFurtherThanNeeded() {
        assertTrue(WebRules.pearlWorth(10, 6, 12, 90) > WebRules.pearlWorth(3, 6, 12, 0));
        assertTrue(WebRules.pearlWorth(15, 15, 12, 0) > WebRules.pearlWorth(30, 30, 25, 0));
    }

    @Test
    void aWebNearlyCutIsLeftToYou() {
        assertTrue(WebRules.leaveToHand(8, 0, 10)); // a sword
        assertFalse(WebRules.leaveToHand(400, 0.5, 10)); // a fist
        assertTrue(WebRules.leaveToHand(400, 0.98, 10));
        assertFalse(WebRules.leaveToHand(Integer.MAX_VALUE, 0.99, 10));
    }
}
