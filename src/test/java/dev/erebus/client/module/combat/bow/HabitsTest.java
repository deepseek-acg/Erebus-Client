package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        // the stop prior 1/(50 + walked) is the old constant 0.02 at 0 and falls from there
        assertEquals(0.02, h.stopChance(0), 1e-9);
        assertEquals(1.0 / 51, h.stopChance(1), 1e-9);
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
        // every walk lasted one tick and ended in a stop
        assertTrue(h.stopChance(1) > 0.2);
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
        assertTrue(h.stopChance(30) > 0.02);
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
        assertTrue(h.startChance(8) > 0.05, "start chance " + h.startChance(8));
        assertEquals(a, h.lastMoving());
    }

    @Test
    void neverMovedHasPriorStartChance() {
        Habits h = new Habits(1);
        for (int i = 0; i < 20; i++) h.add(new Keys(0, 0, false, false, false, false), true);
        assertEquals(0.05, h.startChance(0), 1e-9);
        assertEquals(1.0 / 40, h.startChance(20), 1e-9);
        assertEquals(0, h.stoodFor());
        assertNull(h.lastMoving());
    }

    private static final Keys NONE = new Keys(0, 0, false, false, false, false);

    /** Walks forward exactly 15 ticks then stands exactly 10, six times. */
    private static Habits walk15Stand10() {
        Habits h = new Habits(1);
        for (int n = 0; n < 6; n++) {
            for (int i = 0; i < 15; i++) h.add(strafe(0), true);
            for (int i = 0; i < 10; i++) h.add(NONE, true);
        }
        return h;
    }

    @Test
    void stopsAndStartsFollowTheRunLength() {
        Habits h = walk15Stand10();
        assertTrue(h.stopChance(15) > 0.5, "stop at 15: " + h.stopChance(15));
        assertTrue(h.stopChance(5) < 0.05, "stop at 5: " + h.stopChance(5));
        assertTrue(h.startChance(10) > 0.5, "start at 10: " + h.startChance(10));
        assertTrue(h.startChance(3) < 0.05, "start at 3: " + h.startChance(3));
        assertEquals(15, h.medianWalk());
        assertEquals(10, h.medianStand());
        assertEquals(10, h.stoodFor());
        assertEquals(0, h.walkedFor());
    }

    @Test
    void runHazardIsSurvivalBlendedWithThePrior() {
        Habits h = walk15Stand10();
        // six walks of 15, all ended in a stop: at 15 the learned hazard is 6/6 with weight 6 / (6 + 2)
        assertEquals(1.0 / 65 * 0.25 + 0.75, h.stopChance(15), 1e-12);
        assertEquals(1.0 / 55 * 0.25, h.stopChance(5), 1e-12);
        // no walk lasted 16 ticks, so the prior answers alone
        assertEquals(1.0 / 66, h.stopChance(16), 0);
        // the sixth stand is still going, so five ended stands of 10: weight 5 / (5 + 2)
        assertEquals(1.0 / 30 * 2 / 7 + 5.0 / 7, h.startChance(10), 1e-12);
        assertEquals(1.0 / 31, h.startChance(11), 0);
    }

    @Test
    void noEndedRunsArePriorsExactly() {
        Habits walker = new Habits(1);
        for (int i = 0; i < 30; i++) walker.add(strafe(1), true);
        for (Habits h : new Habits[]{new Habits(1), walker}) {
            for (int n = 0; n <= 60; n++) {
                assertEquals(1 / (50.0 + n), h.stopChance(n), 0);
                assertEquals(1 / (20.0 + n), h.startChance(n), 0);
            }
        }
        assertEquals(30, walker.walkedFor());
        // priors only, the survival telescopes to 50 / (50 + n) and 20 / (20 + n): a walk's median of 50 is past the
        // cap, so a walk is not expected to end; a stand's is 20
        assertEquals(Habits.NO_REVERSAL, walker.medianWalk());
        assertEquals(20, walker.medianStand());
    }

    @Test
    void reversalDoesNotEndAWalk() {
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(strafe(1), true);
        for (int i = 0; i < 3; i++) h.add(strafe(-1), true);
        assertEquals(8, h.walkedFor());
        assertEquals(3, h.heldFor());
        h.add(NONE, true);
        assertEquals(0, h.walkedFor());
        assertEquals(1, h.stoodFor());
        // one walk of 8 ended in a stop: hazard 1 at 8 with weight 1 / 3
        assertEquals(1.0 / 58 * 2 / 3 + 1.0 / 3, h.stopChance(8), 1e-12);
        assertEquals(1.0 / 59, h.stopChance(9), 0);
        h.add(strafe(1), true);
        assertEquals(1, h.walkedFor());
        assertEquals(0, h.stoodFor());
        assertEquals(1.0 / 21 * 2 / 3 + 1.0 / 3, h.startChance(1), 1e-12);
    }

    @Test
    void runsSkipKnocksAndIdleBeforeMoving() {
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(NONE, true);
        // standing before it ever moved is no stand: an idle target is not a stop-go walker
        assertEquals(0, h.stoodFor());
        for (int i = 0; i < 3; i++) h.add(strafe(1), true);
        h.add(KNOCK, true);
        h.add(strafe(1), true);
        assertEquals(4, h.walkedFor());
        h.add(NONE, true);
        h.add(KNOCK, true);
        h.add(NONE, true);
        assertEquals(2, h.stoodFor());
        assertEquals(1.0 / 22, h.startChance(2), 0);
    }

    @Test
    void hoppingNeedsTwoTakeOffsInARow() {
        Habits h = new Habits(1);
        assertFalse(h.hopping());
        h.landed(true);
        assertFalse(h.hopping());
        h.landed(true);
        assertTrue(h.hopping());
    }

    @Test
    void aPlainLandingEndsTheHop() {
        Habits h = new Habits(1);
        h.landed(true);
        h.landed(true);
        h.landed(false);
        assertFalse(h.hopping());
    }
}
