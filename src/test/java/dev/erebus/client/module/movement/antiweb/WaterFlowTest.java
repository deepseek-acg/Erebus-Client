package dev.erebus.client.module.movement.antiweb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.movement.antiweb.WaterFlow.Cell;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WaterFlowTest {
    /** Open air over a floor at y = -1. */
    private static final WaterFlow.Grid FLAT = (x, y, z) -> y >= 0;

    private static Cell c(int x, int y, int z) {
        return new Cell(x, y, z);
    }

    @Test
    void runsStraightDownFirst() {
        Map<Cell, Integer> m = WaterFlow.reach(FLAT, c(0, 2, 0), 10);
        assertEquals(0, m.get(c(0, 2, 0)));
        assertEquals(5, m.get(c(0, 1, 0)));
        assertEquals(10, m.get(c(0, 0, 0)));
        assertNull(m.get(c(1, 0, 0)));
    }

    @Test
    void aSourceSpreadsToTheSidesOnceTheWayDownIsFull() {
        Map<Cell, Integer> m = WaterFlow.reach(FLAT, c(0, 1, 0), 10);
        assertEquals(5, m.get(c(0, 0, 0)));
        assertEquals(10, m.get(c(1, 1, 0)));
        assertEquals(10, m.get(c(1, 0, 0)), "falling water spreads where it comes down");
    }

    @Test
    void onAFloorItSpreadsAllWaysAndRunsOutAfterSevenBlocks() {
        Map<Cell, Integer> m = WaterFlow.reach(FLAT, c(0, 0, 0), 60);
        assertEquals(5, m.get(c(1, 0, 0)));
        assertEquals(5, m.get(c(0, 0, -1)));
        assertEquals(35, m.get(c(7, 0, 0)));
        assertFalse(m.containsKey(c(8, 0, 0)));
    }

    @Test
    void itGoesOnlyTowardsADropNearby() {
        WaterFlow.Grid hole = (x, y, z) -> y >= 0 || x == 3 && z == 0 && y >= -5;
        Map<Cell, Integer> m = WaterFlow.reach(hole, c(0, 0, 0), 25);
        assertEquals(5, m.get(c(1, 0, 0)));
        assertFalse(m.containsKey(c(-1, 0, 0)));
        assertFalse(m.containsKey(c(0, 0, 1)));
        assertEquals(20, m.get(c(3, -1, 0)));
    }

    @Test
    void wallsStopIt() {
        WaterFlow.Grid shaft = (x, y, z) -> x == 0 && z == 0 && y >= 0;
        Map<Cell, Integer> m = WaterFlow.reach(shaft, c(0, 1, 0), 40);
        assertEquals(Set.of(c(0, 1, 0), c(0, 0, 0)), m.keySet());
    }

    @Test
    void waterOnTopOfTheWebsIsTheQuickestWayOut() {
        Set<Cell> webs = Set.of(c(0, 0, 0), c(0, 1, 0));
        double top = WebRules.waterCost(webs, WaterFlow.reach(FLAT, c(0, 2, 0), 20), 0);
        double side = WebRules.waterCost(webs, WaterFlow.reach(FLAT, c(1, 0, 0), 20), 0);
        double far = WebRules.waterCost(webs, WaterFlow.reach(FLAT, c(9, 0, 0), 20), 0);
        assertEquals(10, top);
        assertTrue(side > 1000, "the web at your head stays");
        assertEquals(Double.MAX_VALUE, far);
    }

    @Test
    void aTurnCountsAgainstAWay() {
        Set<Cell> web = Set.of(c(0, 0, 0));
        Map<Cell, Integer> m = WaterFlow.reach(FLAT, c(0, 1, 0), 20);
        assertEquals(5, WebRules.waterCost(web, m, 0));
        assertEquals(7, WebRules.waterCost(web, m, 80));
    }

    @Test
    void aPearlGoesAwayFromTheEnemyAndNotNextToYou() {
        assertTrue(WebRules.pearlWorth(12, 8, 12, 90) > WebRules.pearlWorth(3, 8, 12, 0));
        assertTrue(WebRules.pearlWorth(100, 8, 8, 0) > WebRules.pearlWorth(100, 20, 20, 0));
        assertEquals(Double.NEGATIVE_INFINITY, WebRules.pearlWorth(100, 2, 2, 0));
    }

    @Test
    void aWebNearlyCutIsLeftToYou() {
        assertTrue(WebRules.leaveToHand(8, 0, 10));
        assertFalse(WebRules.leaveToHand(400, 0.5, 10));
        assertTrue(WebRules.leaveToHand(20, 0.6, 10));
        assertFalse(WebRules.leaveToHand(Integer.MAX_VALUE, 0, 10));
    }
}
