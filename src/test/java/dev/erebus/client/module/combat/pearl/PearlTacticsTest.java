package dev.erebus.client.module.combat.pearl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PearlTacticsTest {
    @Test
    void oneBlockUnderThemIsTheBestHeight() {
        double under = PearlTactics.heightValue(-1, 0);
        assertEquals(1, under, 1e-9);
        for (double dy = -6; dy <= 6; dy += 0.25) {
            assertTrue(PearlTactics.heightValue(dy, 0) <= under + 1e-9, "dy " + dy);
            assertTrue(PearlTactics.heightValue(dy, 4) <= under + 1e-9, "dy " + dy + " covered");
        }
    }

    @Test
    void levelIsNeutralAndASlabIsPartway() {
        assertEquals(0, PearlTactics.heightValue(0, 0), 1e-9);
        double slab = PearlTactics.heightValue(-0.5, 0);
        assertTrue(slab > 0 && slab < 1);
    }

    @Test
    void highGroundInTheOpenCosts() {
        assertTrue(PearlTactics.heightValue(1, 0) < 0);
        assertTrue(PearlTactics.heightValue(3, 0) < PearlTactics.heightValue(1, 0));
        // walls take some of the sting out of it
        assertTrue(PearlTactics.heightValue(3, 4) > PearlTactics.heightValue(3, 0));
    }

    @Test
    void aDeepPitIsBad() {
        assertTrue(PearlTactics.heightValue(-5, 0) < 0, "they place over you and you can't reach them");
        assertTrue(PearlTactics.heightValue(-2, 4) > PearlTactics.heightValue(-2, 0), "two down is fine in a hole only");
    }

    @Test
    void holesBeatOpenGround() {
        assertTrue(PearlTactics.coverValue(4) > PearlTactics.coverValue(3));
        assertTrue(PearlTactics.coverValue(3) > PearlTactics.coverValue(2));
        assertTrue(PearlTactics.coverValue(1) < 0);
        assertEquals(PearlTactics.coverValue(0), PearlTactics.coverValue(1), 1e-9);
    }

    @Test
    void crystalBeyondThemIsPreferred() {
        // you're west of them hitting east: a spot east of them is beyond, one west is on your side
        assertEquals(1, PearlTactics.farSide(1, 0, 1, 0), 1e-9);
        assertEquals(0, PearlTactics.farSide(1, 0, -1, 0), 1e-9);
        assertEquals(0.5, PearlTactics.farSide(1, 0, 0, 1), 1e-9);
        assertEquals(0.5, PearlTactics.farSide(1, 0, 0, 0), 1e-9);
    }
}
