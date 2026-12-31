package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A turn takes its time when its click isn't due yet, and none when it is. */
class TurnModelTest {
    @Test
    void aClickThatIsDueIsNeverTurnedToSlowly() {
        for (int slack = 0; slack <= 3; slack++) assertEquals(30f, TurnModel.unhurriedEase(30, slack));
    }

    @Test
    void anUnhurriedTurnStillLandsWithTimeToSpare() {
        for (int slack = 4; slack <= 20; slack++) {
            float ease = TurnModel.unhurriedEase(30, slack);
            assertTrue(ease <= 30 && ease >= 10, slack + " ticks: " + ease);
            for (double angle : new double[]{10, 35, 75}) {
                int ticks = TurnModel.ticks(angle, 4, 1800, 40, ease);
                assertTrue(ticks < slack, angle + " degrees in " + ticks + " of " + slack + " ticks");
            }
        }
        assertTrue(TurnModel.unhurriedEase(30, 10) < 20, "half a second of waiting is used");
    }

    @Test
    void aSlowerProfileIsNotSpedUp() {
        assertEquals(8f, TurnModel.unhurriedEase(8, 12));
    }
}
