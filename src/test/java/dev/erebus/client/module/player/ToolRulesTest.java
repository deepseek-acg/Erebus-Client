package dev.erebus.client.module.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.util.BreakTime;
import org.junit.jupiter.api.Test;

class ToolRulesTest {
    private static final int NO = Integer.MAX_VALUE;

    @Test
    void breakTimesAreTheGames() {
        assertEquals(15, BreakTime.ticks(BreakTime.progress(6, 3, true))); // end stone, iron pickaxe
        assertEquals(188, BreakTime.ticks(BreakTime.progress(8, 50, true))); // obsidian, diamond pickaxe
        assertEquals(24, BreakTime.ticks(BreakTime.progress(1, 0.8, true))); // wool by hand
        assertEquals(1, BreakTime.ticks(BreakTime.progress(1, 0, true))); // grass
        assertEquals(BreakTime.NEVER, BreakTime.ticks(BreakTime.progress(8, -1, true))); // bedrock
    }

    @Test
    void theFastestToolWins() {
        assertEquals(2, ToolRules.pick(new int[]{450, 60, 15, 30}, 0, 0));
        assertEquals(1, ToolRules.pick(new int[]{450, 15, 15}, 0, 0)); // the first of equal ones
    }

    @Test
    void aToolNoFasterStaysInTheHotbar() {
        assertEquals(-1, ToolRules.pick(new int[]{15, 15, 450}, 0, 0));
        assertEquals(-1, ToolRules.pick(new int[]{1, 1, 1}, 0, 0)); // breaks at once with anything
        assertEquals(-1, ToolRules.pick(new int[]{NO, NO}, 0, 0));
    }

    @Test
    void aBlockNearlyBrokenIsFinishedWithWhatIsInHand() {
        assertEquals(1, ToolRules.pick(new int[]{100, 30}, 0, 0.5));
        assertEquals(-1, ToolRules.pick(new int[]{100, 30}, 0, 0.7));
        assertEquals(-1, ToolRules.pick(new int[]{100, 30}, 0, 0.9));
    }

    @Test
    void theDelayStaysInItsRange() {
        assertEquals(50, ToolRules.delay(50, 150, 0));
        assertEquals(100, ToolRules.delay(50, 150, 0.5));
        assertEquals(150, ToolRules.delay(50, 150, 1));
        assertEquals(0, ToolRules.delay(0, 0, 0.7));
    }

    @Test
    void wornToolsAreSaved() {
        assertTrue(ToolRules.worn(250, 245, 5));
        assertFalse(ToolRules.worn(250, 244, 5));
        assertFalse(ToolRules.worn(0, 0, 5)); // not something that wears
    }
}
