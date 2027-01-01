package dev.erebus.arena;

import dev.erebus.client.bot.Step;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: what the line about a fighter's feet adds up. */
class FeetCountTest {
    private final FeetCount count = new FeetCount();

    private static Step step(int forward, int left, boolean jump) {
        return new Step(forward, left, jump, forward == 1, List.of());
    }

    private void tick(Step step) {
        count.tick(step, false, false, 0);
    }

    private double turns() {
        return count.turnsPerSecond();
    }

    @Test
    void theLineHasAFixedForm() {
        count.tick(step(1, 0, false), true, false, 1_000_000);
        count.tick(step(1, 1, false), true, false, 3_000_000);
        count.tick(step(0, 1, false), false, false, 500_000);
        count.tick(null, false, true, 100_000);
        assertEquals("feet match=7 fighter=feet-dodge ticks=4 chosen=75.0% forward=50.0% reach=50.0% keptoff=25.0% "
                + "turns=13.33 avgms=1.500 worstms=3.000", count.line(7, "feet-dodge"));
    }

    @Test
    void aTurnIsAnotherForwardOrLeft() {
        for (int i = 0; i < 10; i++) tick(step(1, 0, false));
        for (int i = 0; i < 10; i++) tick(step(1, 1, false));
        assertEquals(1, turns(), 1e-9); // one in a second
    }

    @Test
    void aJumpIsNoTurn() {
        for (int i = 0; i < 20; i++) tick(step(1, 0, i % 2 == 0));
        assertEquals(0, turns());
    }

    @Test
    void ticksWithoutAChoiceNeitherTurnNorCountAsTime() {
        for (int i = 0; i < 10; i++) tick(step(1, 0, false));
        for (int i = 0; i < 50; i++) tick(null);
        for (int i = 0; i < 9; i++) tick(step(-1, 0, false));
        tick(step(0, 1, false));
        assertEquals(1, turns(), 1e-9); // only the last: after the gap there is no tick before to compare with
    }

    @Test
    void theAverageLeavesOutTicksWithoutAChoice() {
        count.tick(step(0, 0, false), false, false, 2_000_000);
        for (int i = 0; i < 9; i++) count.tick(null, false, true, 0);
        assertEquals(2, count.averageMs(), 1e-9);
    }

    @Test
    void aMatchWithoutATickIsAllZeros() {
        assertEquals("feet match=0 fighter=feet ticks=0 chosen=0.0% forward=0.0% reach=0.0% keptoff=0.0% turns=0.00 "
                + "avgms=0.000 worstms=0.000", count.line(0, "feet"));
    }
}
