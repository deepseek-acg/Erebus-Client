package dev.erebus.arena.client;

import dev.erebus.arena.client.AnchorTurns.Phase;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: whose turn it is when a fighter opens with anchors. */
class AnchorTurnsTest {
    private static final double CLOSE = 2, FAR = 6;
    private final AnchorTurns turns = new AnchorTurns();

    private Phase run(int ticks, double distance) {
        Phase p = null;
        for (int i = 0; i < ticks; i++) p = turns.tick(false, distance);
        return p;
    }

    private void charged(double distance) {
        assertEquals(Phase.BLAST, turns.tick(true, distance));
    }

    @Test
    void itOpensWithAnAnchor() {
        assertEquals(Phase.ANCHOR, turns.tick(false, FAR));
    }

    @Test
    void aChargeLeavesTimeForTheBlastThenItPresses() {
        charged(CLOSE);
        assertEquals(Phase.BLAST, run(7, CLOSE));
        assertEquals(Phase.PRESS, run(1, CLOSE));
    }

    @Test
    void itPearlsAfterSomebodyThrownOutOfReach() {
        charged(FAR);
        assertEquals(Phase.PEARL, run(8, FAR));
        assertEquals(Phase.PEARL, run(24, FAR));
        assertEquals(Phase.PRESS, run(1, FAR));
    }

    @Test
    void thePearlIsOverOnceTheyAreInReach() {
        charged(FAR);
        assertEquals(Phase.PEARL, run(8, FAR));
        assertEquals(Phase.PRESS, run(1, CLOSE));
    }

    @Test
    void itGivesUpOnAnAnchorThatNeverComes() {
        assertEquals(Phase.ANCHOR, run(80, CLOSE));
        assertEquals(Phase.PRESS, run(1, CLOSE));
    }

    @Test
    void itGoesBackToAnchorsWhenThereIsRoom() {
        run(81, CLOSE);
        assertEquals(Phase.PRESS, run(59, 4));
        assertEquals(Phase.ANCHOR, run(1, 4));
    }

    @Test
    void itKeepsPressingWhileTheyAreClose() {
        run(81, CLOSE);
        assertEquals(Phase.PRESS, run(200, 3.2));
    }
}
