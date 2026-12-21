package dev.erebus.client.module.combat.clicker;

import dev.erebus.client.module.combat.clicker.ClickerRealism.Phase;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the long-hold drop, the slow and fast periods, and the speed limits Realistic mode keeps. */
class ClickerRealismTest {
    @Test
    void aHoldOnlySlowsDownAfterItsDelay() {
        assertEquals(0, ClickerRealism.fatigueCps(3.9, 4, 0.8, 4), 1e-9);
        assertEquals(0, ClickerRealism.fatigueCps(4, 4, 0.8, 4), 1e-9);
        assertEquals(0.8, ClickerRealism.fatigueCps(5, 4, 0.8, 4), 1e-9);
        assertEquals(1.6, ClickerRealism.fatigueCps(6, 4, 0.8, 4), 1e-9);
        assertEquals(4, ClickerRealism.fatigueCps(30, 4, 0.8, 4), 1e-9); // it stops at the cap
    }

    @Test
    void driftCanBeTurnedOff() {
        assertEquals(0, ClickerRealism.fatigueCps(30, 4, 0, 4), 1e-9); // no rate
        assertEquals(0, ClickerRealism.fatigueCps(30, 4, 0.8, 0), 1e-9); // no cap
        assertEquals(0, ClickerRealism.fatigueCps(Double.NaN, 4, 0.8, 4), 1e-9);
    }

    @Test
    void theSpeedNeverFallsBelowOneCps() {
        assertEquals(8, ClickerRealism.speed(10, 2), 1e-9);
        assertEquals(10, ClickerRealism.speed(10, -3), 1e-9); // fatigue is never a speed-up
        assertEquals(ClickerRealism.MIN_CPS, ClickerRealism.speed(2, 10), 1e-9);
        assertEquals(ClickerRealism.MIN_CPS, ClickerRealism.speed(0.2, 0), 1e-9);
    }

    @Test
    void aPeriodMovesTheTargetWithinTheSetRange() {
        assertEquals(7.5, ClickerRealism.phaseTarget(10, -0.25, 12), 1e-9); // slow
        assertEquals(10, ClickerRealism.phaseTarget(8, 0.25, 12), 1e-9);    // fast
        assertEquals(12, ClickerRealism.phaseTarget(10, 0.25, 12), 1e-9);   // never above the high end
        assertEquals(ClickerRealism.MIN_CPS, ClickerRealism.phaseTarget(2, -0.9, 12), 1e-9);
        assertEquals(10, ClickerRealism.phaseTarget(10, 0, 12), 1e-9);       // between periods
    }

    @Test
    void aFastPeriodRollsUnderTheChanceAndSlowsOtherwise() {
        Phase fast = ClickerRealism.pickPhase(2, 1.5, 0.25, 0.35, 0.34, 1, 0.5, 0.5);
        assertTrue(fast.factor() > 0); // under the chance is a speed-up
        assertEquals(0.25, fast.factor(), 1e-9); // full size with rollSize 1
        Phase slow = ClickerRealism.pickPhase(2, 1.5, 0.25, 0.35, 0.35, 0, 0.5, 0.5);
        assertTrue(slow.factor() < 0); // the chance itself is slow
        assertEquals(-0.125, slow.factor(), 1e-9); // half the size with rollSize 0
        Phase none = ClickerRealism.pickPhase(2, 1.5, 0, 0.35, 0, 1, 0.5, 0.5);
        assertEquals(0, none.factor(), 1e-9); // zero amount keeps the speed as it was
    }

    @Test
    void periodLengthAndGapVaryAroundTheirSettings() {
        Phase short_ = ClickerRealism.pickPhase(2, 1.5, 0.25, 0.5, 0.9, 0.5, 0, 0);
        assertEquals(1.125, short_.lengthSeconds(), 1e-9); // 0.75 of 1.5
        assertEquals(1.0, short_.gapSeconds(), 1e-9);       // 0.5 of 2
        Phase long_ = ClickerRealism.pickPhase(2, 1.5, 0.25, 0.5, 0.9, 0.5, 1, 1);
        assertEquals(1.875, long_.lengthSeconds(), 1e-9); // 1.25 of 1.5
        assertEquals(3.0, long_.gapSeconds(), 1e-9);      // 1.5 of 2
    }

    @Test
    void theChanceEndsPickAlwaysFastOrAlwaysSlow() {
        assertTrue(ClickerRealism.pickPhase(2, 1, 0.25, 1, 0.999, 0.5, 0.5, 0.5).factor() > 0);
        assertTrue(ClickerRealism.pickPhase(2, 1, 0.25, 0, 0, 0.5, 0.5, 0.5).factor() < 0);
    }
}
