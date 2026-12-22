package dev.erebus.client.module.player;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class BurrowRulesTest {
    private static boolean has(List<int[]> cells, int x, int y, int z) {
        return cells.stream().anyMatch(c -> c[0] == x && c[1] == y && c[2] == z);
    }

    @Test
    void oneBlockHasFourSidesTwoHighAndARoof() {
        List<int[]> s = BurrowRules.shell(0.2, 0.2, 0.8, 0.8, 64);
        assertEquals(9, s.size());
        for (int y = 64; y <= 65; y++) {
            assertTrue(has(s, 1, y, 0) && has(s, -1, y, 0) && has(s, 0, y, 1) && has(s, 0, y, -1));
        }
        assertTrue(has(s, 0, 66, 0));
        assertFalse(has(s, 0, 64, 0)); // never where you stand
    }

    @Test
    void aBodyAcrossTwoBlocksIsClosedInAsAWhole() {
        List<int[]> s = BurrowRules.shell(0.7, 0.2, 1.3, 0.8, 64); // over x 0 and 1
        assertEquals(6 * 2 + 2, s.size());
        assertTrue(has(s, -1, 64, 0) && has(s, 2, 64, 0));
        assertFalse(has(s, 0, 64, 0) || has(s, 1, 64, 0));
    }

    @Test
    void touchingTheNextBlockIsNotStandingInIt() {
        assertEquals(9, BurrowRules.shell(0, 0.2, 0.6, 0.8, 64).size());
        assertEquals(9, BurrowRules.shell(-1, -0.8, -0.4, -0.2, 64).size());
    }

    @Test
    void theTunnelStaysOpen() {
        int[] mined = {1, 65, 0};
        assertTrue(BurrowRules.tunnel(new int[]{1, 64, 0}, mined, 0.5, 0.5, 4.5, 0.5)); // under the block being mined
        assertFalse(BurrowRules.tunnel(new int[]{-1, 64, 0}, mined, 0.5, 0.5, 4.5, 0.5)); // your back
        assertFalse(BurrowRules.tunnel(new int[]{0, 64, 1}, mined, 0.5, 0.5, 4.5, 0.5));
        // the bed's side is left open even while you mine beside it
        assertTrue(BurrowRules.tunnel(new int[]{1, 64, 0}, new int[]{0, 65, 1}, 0.5, 0.5, 4.5, 0.5));
        assertFalse(BurrowRules.tunnel(new int[]{0, 66, 0}, mined, 0.5, 0.5, 4.5, 0.5)); // the roof
    }

    @Test
    void diggingDownClosesEverySide() {
        int[] mined = {0, 63, 0};
        for (int[] side : new int[][]{{1, 64, 0}, {-1, 64, 0}, {0, 64, 1}, {0, 64, -1}}) {
            assertFalse(BurrowRules.tunnel(side, mined, 0.5, 0.5, 1.0, 0.5));
        }
    }

    @Test
    void theLineGoesThroughEveryBlockOnce() {
        List<int[]> l = BurrowRules.line(new double[]{0.5, 1.5, 0.5}, new double[]{3.5, 1.5, 0.5});
        assertEquals(4, l.size());
        assertArrayEquals(new int[]{0, 1, 0}, l.get(0));
        assertArrayEquals(new int[]{3, 1, 0}, l.get(3));
        assertEquals(1, BurrowRules.line(new double[]{0.5, 1.5, 0.5}, new double[]{0.5, 1.5, 0.5}).size());
        assertArrayEquals(new int[]{-1, 0, 0}, BurrowRules.line(new double[]{0.5, 0.5, 0.5},
                new double[]{-0.5, 0.5, 0.5}).get(1));
    }

    @Test
    void onlyALongDigIsWorthIt() {
        assertFalse(BurrowRules.needed(30, 3)); // wool, wood and end stone with iron tools
        assertTrue(BurrowRules.needed(188, 3)); // a layer of obsidian
        assertFalse(BurrowRules.needed(0, 0)); // nothing in the way
        assertTrue(BurrowRules.needed(1, 0));
    }

    @Test
    void aBlockWellUnderWayIsFinishedFirst() {
        assertFalse(BurrowRules.losesTooMuch(188, 0, 10));
        assertTrue(BurrowRules.losesTooMuch(188, 0.1, 10));
        assertFalse(BurrowRules.losesTooMuch(15, 0.6, 10));
    }
}
