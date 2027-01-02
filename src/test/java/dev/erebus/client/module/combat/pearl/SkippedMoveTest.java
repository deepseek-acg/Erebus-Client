package dev.erebus.client.module.combat.pearl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which movement packet a Paper server throws away after a teleport. */
class SkippedMoveTest {
    private static final double NO_POS = Double.NaN;
    private static final float NO_ROT = Float.NaN;

    private static SkippedMove landed() {
        SkippedMove s = new SkippedMove();
        s.teleported(0, 64, 0, 0, 20);
        return s;
    }

    @Test
    void runningOnAfterATeleportKeepsTheMarkUntilAnItemIsUsedWhileTurning() {
        SkippedMove s = landed();
        for (int i = 1; i < 9; i++) assertFalse(s.moved(0, 64, 0.28 * i, NO_ROT, NO_ROT));
        assertTrue(s.due());
        s.used(0, -89);
        assertTrue(s.moved(0, 64, 0.28 * 9, 0, -89), "the move after the use is dropped");
        assertFalse(s.due());
        assertFalse(s.moved(0, 64, 0.28 * 10, 0, -90), "and only that one");
    }

    @Test
    void withoutATeleportNothingIsDropped() {
        SkippedMove s = new SkippedMove();
        s.moved(0, 64, 0, 0, 20);
        s.used(0, -89);
        assertFalse(s.moved(0, 64, 0.28, 0, -89));
    }

    @Test
    void usingAnItemWithTheSameViewCostsNothing() {
        SkippedMove s = landed();
        s.moved(0, 64, 0.28, NO_ROT, NO_ROT);
        s.used(0, 20);
        assertFalse(s.moved(0, 64, 0.56, NO_ROT, NO_ROT));
        assertTrue(s.due());
    }

    @Test
    void lookingAroundALittleWhileStandingIsPaidByTheFirstStep() {
        SkippedMove s = landed();
        assertFalse(s.moved(NO_POS, 0, 0, 4, 20));
        assertTrue(s.moved(0, 64, 0.1, NO_ROT, NO_ROT));
        assertFalse(s.due());
    }

    @Test
    void aViewPastHalfATurnIsNeverTheOneTheServerHolds() {
        SkippedMove s = landed();
        assertFalse(s.moved(0, 64, 0.28, 200, 20));
        assertTrue(s.moved(0, 64, 0.56, 200, 20), "200 told, -160 held");
    }
}
