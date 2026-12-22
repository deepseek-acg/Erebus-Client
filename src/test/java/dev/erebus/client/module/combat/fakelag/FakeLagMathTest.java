package dev.erebus.client.module.combat.fakelag;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure FakeLag timing rules for Dynamic, Repel and Transmission Offset. */
class FakeLagMathTest {
    @Test
    void dynamicLagsOnlyWhileClosingInOutsideReach() {
        // Outside reach, inside combat range, closing in or standing still: full Delay.
        assertEquals(400, FakeLagMath.dynamicTargetMs(5.0, 3.0, 0.2, 0, 400, true), 1e-9);
        assertEquals(400, FakeLagMath.dynamicTargetMs(3.26, 3.0, 0.0, 0, 400, true), 1e-9);
        assertEquals(400, FakeLagMath.dynamicTargetMs(8.0, 3.0, 0.0, 0, 400, true), 1e-9, "combat range edge");
        // Moving away: lagging would leave the server with the closer position, so no delay.
        assertEquals(0, FakeLagMath.dynamicTargetMs(5.0, 3.0, -0.06, 300, 400, true), 1e-9);
        assertEquals(400, FakeLagMath.dynamicTargetMs(5.0, 3.0, -0.04, 300, 400, true), 1e-9, "small drift");
        // No target, too far, or bad input.
        assertEquals(0, FakeLagMath.dynamicTargetMs(-1, 3.0, 0.2, 300, 400, true), 1e-9);
        assertEquals(0, FakeLagMath.dynamicTargetMs(8.01, 3.0, 0.2, 300, 400, true), 1e-9);
        assertEquals(0, FakeLagMath.dynamicTargetMs(Double.NaN, 3.0, 0.2, 300, 400, true), 1e-9);
        assertEquals(1000, FakeLagMath.dynamicTargetMs(5.0, 3.0, 0.2, 0, 5000, true), 1e-9, "delay clamp");
    }

    @Test
    void dynamicKeepsItsDelayInReachUntilReleasedWhenAsked() {
        assertEquals(320, FakeLagMath.dynamicTargetMs(3.0, 3.0, 0.2, 320, 400, true), 1e-9);
        assertEquals(320, FakeLagMath.dynamicTargetMs(3.25, 3.0, 0.0, 320, 400, true), 1e-9, "reach margin");
        assertEquals(320, FakeLagMath.dynamicTargetMs(0.0, 3.0, 0.2, 320, 400, true), 1e-9, "eye inside the box");
        assertEquals(0, FakeLagMath.dynamicTargetMs(0.0, 3.0, 0.2, 320, 400, false), 1e-9);
        assertEquals(0, FakeLagMath.dynamicTargetMs(3.25, 3.0, -0.3, 320, 400, true), 1e-9, "moving away drops it");
        assertEquals(0, FakeLagMath.dynamicTargetMs(0.0, 3.0, -0.3, 320, 400, true), 1e-9, "retreat in the box");
        assertEquals(0, FakeLagMath.dynamicTargetMs(3.0, 3.0, 0.2, 320, 400, false), 1e-9);
    }

    @Test
    void dynamicRisesFasterThanTheOtherModes() {
        double rise = FakeLagMath.DYNAMIC_RISE_MS_PER_TICK;
        assertEquals(50, FakeLagMath.slewDelayMs(0, 400, rise), 1e-9);
        double delay = 0;
        for (int tick = 0; tick < 8; tick++) delay = FakeLagMath.slewDelayMs(delay, 400, rise);
        assertEquals(400, delay, 1e-9, "400 ms after 8 ticks");
        assertEquals(375, FakeLagMath.slewDelayMs(400, 0, rise), 1e-9, "falls as before");
        assertEquals(10, FakeLagMath.slewDelayMs(0, 400), 1e-9, "other modes unchanged");
    }

    @Test
    void closingSpeedIsTheVelocityAlongTheDirectionToTheTarget() {
        assertEquals(0.28, FakeLagMath.closingSpeed(4, 0, 0.28, 0), 1e-9);
        assertEquals(-0.28, FakeLagMath.closingSpeed(4, 0, -0.28, 0), 1e-9);
        assertEquals(0, FakeLagMath.closingSpeed(0, 4, 0.28, 0), 1e-9, "strafing");
        assertEquals(0.2 * Math.sqrt(0.5) * 2, FakeLagMath.closingSpeed(3, 3, 0.2, 0.2), 1e-9);
        assertEquals(0, FakeLagMath.closingSpeed(0, 0, 0.28, 0), 1e-9, "on top of it");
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
    void repelDropsWhileMovingAwayAndRejectsBadReach() {
        assertEquals(50, FakeLagMath.repelBaseMs(5.625, 3.0, 100, 0.2), 1e-9);
        assertEquals(50, FakeLagMath.repelBaseMs(5.625, 3.0, 100, -0.04), 1e-9, "small drift");
        assertEquals(0, FakeLagMath.repelBaseMs(5.625, 3.0, 100, -0.06), 1e-9, "retreat");
        assertEquals(0, FakeLagMath.repelBaseMs(5.0, -1.0, 100), 1e-9, "bad reach");
        assertEquals(0, FakeLagMath.repelBaseMs(7.5, 7.75, 100), 1e-9, "inside a large reach");
        assertEquals(0, FakeLagMath.dynamicTargetMs(5.0, -1.0, 0.2, 0, 400, true), 1e-9, "bad reach");
    }

    @Test
    void transmissionOffsetIsZeroAndExactWhenOff() {
        assertEquals(100, FakeLagMath.withOffset(100, 0, 0.0), 1e-9);
        assertEquals(100, FakeLagMath.withOffset(100, 0, 1.0), 1e-9);
        assertEquals(100, FakeLagMath.withOffset(100, 0, 0.37), 1e-9);
        assertEquals(100, FakeLagMath.withOffset(100, 20, Double.NaN), 1e-9, "bad roll is neutral");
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

    @Test
    void anAttackReleasesTheQueueForAnyoneYouFight() {
        assertTrue(FakeLagMath.attackReleases(true, false, false));   // visible or not, a monster or not
        assertFalse(FakeLagMath.attackReleases(false, false, false)); // a crystal, an item frame, someone dead
        assertFalse(FakeLagMath.attackReleases(true, true, false));   // an armour stand
        assertFalse(FakeLagMath.attackReleases(true, false, true));   // a teammate, a Friend, someone in creative
    }
}
