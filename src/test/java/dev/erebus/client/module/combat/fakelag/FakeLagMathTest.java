package dev.erebus.client.module.combat.fakelag;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure FakeLag timing rules for Dynamic, Repel and Transmission Offset. */
class FakeLagMathTest {
    @Test
    void dynamicHoldsOnlyBetweenReachMarginAndCombatRange() {
        assertFalse(FakeLagMath.dynamicActive(3.25, 3.0), "exactly at the reach margin");
        assertTrue(FakeLagMath.dynamicActive(3.26, 3.0));
        assertTrue(FakeLagMath.dynamicActive(8.0, 3.0), "at the combat range edge");
        assertFalse(FakeLagMath.dynamicActive(8.01, 3.0));
        assertFalse(FakeLagMath.dynamicActive(2.5, 3.0));
        assertFalse(FakeLagMath.dynamicActive(Double.NaN, 3.0));
    }

    @Test
    void repelBaseScalesLinearlyFromCombatEdgeToReachMargin() {
        // reach 3 -> nearest 3.25, far 8.0, span 4.75; midpoint 5.625 gives half Delay.
        assertEquals(0, FakeLagMath.repelBaseMs(3.25, 3.0, 100), 1e-9);
        assertEquals(50, FakeLagMath.repelBaseMs(5.625, 3.0, 100), 1e-9);
        assertEquals(0, FakeLagMath.repelBaseMs(8.0, 3.0, 100), 1e-9);
        assertEquals(0, FakeLagMath.repelBaseMs(8.5, 3.0, 100), 1e-9);
        assertTrue(FakeLagMath.repelBaseMs(3.3, 3.0, 100) > 98);
        assertTrue(FakeLagMath.repelBaseMs(7.9, 3.0, 100) < 3);
    }

    @Test
    void repelBaseClampsDelayAndNeverExceedsMaximum() {
        double atCap = FakeLagMath.repelBaseMs(3.5, 3.0, 1000);
        assertEquals(atCap, FakeLagMath.repelBaseMs(3.5, 3.0, 5000), 1e-9);
        assertTrue(atCap <= 1000);
        assertEquals(0, FakeLagMath.repelBaseMs(3.5, 3.0, 0), 1e-9);
        assertEquals(0, FakeLagMath.repelBaseMs(3.5, 3.0, -50), 1e-9);
    }

    @Test
    void transmissionOffsetIsZeroAndExactWhenOff() {
        assertEquals(100, FakeLagMath.withOffset(100, 0, 0.0), 1e-9);
        assertEquals(100, FakeLagMath.withOffset(100, 0, 1.0), 1e-9);
        assertEquals(100, FakeLagMath.withOffset(100, 0, 0.37), 1e-9);
    }

    @Test
    void transmissionOffsetIsSymmetricAndClamped() {
        assertEquals(80, FakeLagMath.withOffset(100, 20, 0.0), 1e-9);
        assertEquals(120, FakeLagMath.withOffset(100, 20, 1.0), 1e-9);
        assertEquals(100, FakeLagMath.withOffset(100, 20, 0.5), 1e-9);
        assertEquals(0, FakeLagMath.withOffset(10, 50, 0.0), 1e-9);
        assertEquals(1000, FakeLagMath.withOffset(950, 100, 1.0), 1e-9);
        assertEquals(0, FakeLagMath.withOffset(0, 100, 1.0), 1e-9);
        assertEquals(300, FakeLagMath.withOffset(500, 500, 0.0), 1e-9, "offset clamp");
        assertEquals(700, FakeLagMath.withOffset(500, 500, 1.0), 1e-9, "offset clamp");
    }

    @Test
    void delaySlewsUpAndDownByBoundedSteps() {
        assertEquals(10, FakeLagMath.slewDelayMs(Double.NaN, 100), 1e-9, "NaN current starts from zero");
        assertEquals(10, FakeLagMath.slewDelayMs(0, 100), 1e-9);
        assertEquals(4, FakeLagMath.slewDelayMs(0, 4), 1e-9, "small target is reached exactly");
        assertEquals(100, FakeLagMath.slewDelayMs(95, 100), 1e-9);
        assertEquals(1000, FakeLagMath.slewDelayMs(995, 5000), 1e-9);
        assertEquals(75, FakeLagMath.slewDelayMs(100, 0), 1e-9);
        assertEquals(0, FakeLagMath.slewDelayMs(10, 0), 1e-9);
        assertEquals(0, FakeLagMath.slewDelayMs(5, Double.NaN), 1e-9, "NaN target counts as zero");
        assertEquals(1000, FakeLagMath.slewDelayMs(2000, 2000), 1e-9, "inputs are clamped");
    }

    @Test
    void millisecondsConvertToNanosWithinCap() {
        assertEquals(100_000_000L, FakeLagMath.msToNanos(100));
        assertEquals(0, FakeLagMath.msToNanos(-1));
        assertEquals(0, FakeLagMath.msToNanos(Double.NaN));
        assertEquals(1_000_000_000L, FakeLagMath.msToNanos(5000));
    }
}
