package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.combat.bow.InputGuess.Keys;
import org.junit.jupiter.api.Test;

class HabitsTest {
    private static Keys strafe(int s) {
        return new Keys(1, s, false, true, false, false);
    }

    private static Keys jumping() {
        return new Keys(1, 0, true, true, false, false);
    }

    private static final Keys KNOCK = new Keys(0, 0, false, false, false, true);

    @Test
    void learnsAStrafeRhythm() {
        Habits h = new Habits(1);
        for (int i = 0; i < 72; i++) h.add(strafe((i / 6) % 2 == 0 ? 1 : -1), true);
        assertTrue(h.switchChance(6) > 0.5);
        assertTrue(h.switchChance(2) < 0.2);
    }

    @Test
    void learnsHopping() {
        Habits h = new Habits(1);
        for (int i = 0; i < 20; i++) {
            h.add(jumping(), true);
            for (int j = 0; j < 8; j++) h.add(strafe(0), false);
        }
        assertTrue(h.jumpChance() > 0.3);
    }

    @Test
    void priorsWithNoHistory() {
        Habits h = new Habits(1);
        assertEquals(0.03, h.jumpChance(), 1e-9);
        assertEquals(0.02, h.stopChance(), 1e-9);
        assertEquals(1.0 / 15, h.switchChance(5), 1e-9);
        assertEquals(0, h.heldFor());
    }

    @Test
    void priorHazardFallsWithHoldLength() {
        Habits h = new Habits(1);
        assertEquals(0.1, h.switchChance(0), 1e-9);
        assertEquals(0.05, h.switchChance(10), 1e-9);
        assertEquals(0.025, h.switchChance(30), 1e-9);
    }

    @Test
    void knocksAreIgnored() {
        Habits h = new Habits(1);
        for (int i = 0; i < 3; i++) h.add(strafe(1), true);
        h.add(KNOCK, true);
        for (int i = 0; i < 3; i++) h.add(strafe(1), true);
        assertEquals(6, h.heldFor());
        h.add(strafe(-1), true);
        // one completed hold of 6; had the knock split it, no hold would reach 6 and the prior (1/16) would answer
        assertTrue(h.switchChance(6) > 0.3);
    }

    @Test
    void zeroTrustIsPriorOnly() {
        Habits h = new Habits(0);
        for (int i = 0; i < 72; i++) h.add(strafe((i / 6) % 2 == 0 ? 1 : -1), true);
        assertEquals(1.0 / 16, h.switchChance(6), 1e-9);
    }

    @Test
    void stopsAreLearned() {
        Habits h = new Habits(1);
        for (int i = 0; i < 30; i++) {
            h.add(strafe(1), true);
            h.add(new Keys(0, 0, false, false, false, false), true);
        }
        assertTrue(h.stopChance() > 0.2);
    }

    @Test
    void stopsAreNotReversals() {
        Habits h = new Habits(1);
        for (int n = 0; n < 4; n++) {
            for (int i = 0; i < 30; i++) h.add(strafe(1), true);
            for (int i = 0; i < 5; i++) h.add(new Keys(0, 0, false, false, false, false), true);
        }
        // the holds ended by letting go, never by reversing, so no reversal was seen at any length
        assertTrue(h.switchChance(30) <= 1.0 / (10 + 30) + 1e-9);
        assertTrue(h.stopChance() > 0.02);
    }

    @Test
    void releasedHoldsStayInTheDenominator() {
        Habits h = new Habits(1);
        Keys none = new Keys(0, 0, false, false, false, false);
        for (int n = 0; n < 4; n++) {
            for (int i = 0; i < 6; i++) h.add(strafe(1), true);
            for (int i = 0; i < 20; i++) h.add(strafe(-1), true);
            for (int i = 0; i < 3; i++) h.add(none, true);
        }
        // 4 reversed holds of 6 among 8 holds of at least 6: about 0.5 raw, well under an all-reversed 1.0
        double at6 = h.switchChance(6);
        assertTrue(at6 > 0.3 && at6 < 0.5, "hazard at 6 was " + at6);
        // the 20-tick holds were released, never reversed; counting them as events would give a hazard of 1 here
        assertTrue(h.switchChance(20) <= 1.0 / (10 + 20) + 1e-9);
    }

    @Test
    void medianHoldOfARhythm() {
        Habits h = new Habits(1);
        for (int i = 0; i < 72; i++) h.add(strafe((i / 6) % 2 == 0 ? 1 : -1), true);
        assertEquals(6, h.medianHold(), 1);
        // priors only: S(n) = 10 / (10 + n) reaches one half at n = 10
        assertEquals(10, new Habits(1).medianHold());
    }

    @Test
    void startChanceLearnsStopGo() {
        Habits h = new Habits(1);
        Keys a = new Keys(0, 1, false, false, false, false);
        Keys none = new Keys(0, 0, false, false, false, false);
        assertNull(h.lastMoving());
        for (int n = 0; n < 6; n++) {
            for (int i = 0; i < 10; i++) h.add(a, true);
            for (int i = 0; i < 8; i++) h.add(none, true);
        }
        assertTrue(h.startChance() > 0.05, "start chance " + h.startChance());
        assertEquals(a, h.lastMoving());
    }

    @Test
    void neverMovedHasPriorStartChance() {
        Habits h = new Habits(1);
        for (int i = 0; i < 20; i++) h.add(new Keys(0, 0, false, false, false, false), true);
        assertEquals(0.05, h.startChance(), 1e-9);
        assertNull(h.lastMoving());
    }
}
