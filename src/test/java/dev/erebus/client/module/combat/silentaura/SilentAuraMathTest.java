package dev.erebus.client.module.combat.silentaura;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: Silent Aura's aim speed, cone, target scores, cooldown, trigger waits, CPS gap and item words. */
class SilentAuraMathTest {
    @Test
    void aimSpeedRisesWithTheSettingAndDefaultsNearNineHundred() {
        assertEquals(230f, SilentAuraMath.aimSpeed(1), 1e-6);
        assertEquals(890f, SilentAuraMath.aimSpeed(7), 1e-6);
        assertEquals(1_220f, SilentAuraMath.aimSpeed(10), 1e-6);
        assertTrue(SilentAuraMath.aimSpeed(2) > SilentAuraMath.aimSpeed(1));
        assertTrue(SilentAuraMath.aimSpeed(10) > SilentAuraMath.aimSpeed(9));
        // a hand-edited config is clamped, not trusted
        assertEquals(SilentAuraMath.aimSpeed(1), SilentAuraMath.aimSpeed(-5), 1e-6);
        assertEquals(SilentAuraMath.aimSpeed(10), SilentAuraMath.aimSpeed(99), 1e-6);
    }

    @Test
    void anglesWrapAndTheConeIsHalfEachSide() {
        assertEquals(10, SilentAuraMath.wrapDegrees(370), 1e-9);
        assertEquals(-10, SilentAuraMath.wrapDegrees(-370), 1e-9);
        assertEquals(-180, SilentAuraMath.wrapDegrees(180), 1e-9);
        assertEquals(-180, SilentAuraMath.wrapDegrees(-180), 1e-9);
        assertEquals(0, SilentAuraMath.angleBetween(10, 20, 370, 20), 1e-9);
        assertEquals(5, SilentAuraMath.angleBetween(0, 0, 3, 4), 1e-9);
        assertTrue(SilentAuraMath.inCone(59, 120));
        assertTrue(SilentAuraMath.inCone(60, 120));
        assertFalse(SilentAuraMath.inCone(61, 120));
        assertTrue(SilentAuraMath.inCone(180, 360));
        assertTrue(SilentAuraMath.inCone(180.0001, 360)); // straight behind, after float rounding
        assertFalse(SilentAuraMath.inCone(121, 240));
    }

    @Test
    void targetModesPreferTheRightEnd() {
        assertEquals(3, SilentAuraMath.score("Distance", 3, 40, 10, 5, 20), 1e-9);
        assertEquals(40, SilentAuraMath.score("Yaw", 3, 40, 10, 5, 20), 1e-9);
        assertEquals(10, SilentAuraMath.score("Armor", 3, 40, 10, 5, 20), 1e-9);
        assertEquals(-5, SilentAuraMath.score("Threat", 3, 40, 10, 5, 20), 1e-9);
        assertEquals(20, SilentAuraMath.score("Health", 3, 40, 10, 5, 20), 1e-9);
        assertEquals(3, SilentAuraMath.score("unknown", 3, 40, 10, 5, 20), 1e-9);
        assertEquals(2.25, SilentAuraMath.stickyScore(3, true, 0.75), 1e-9);
        assertEquals(3, SilentAuraMath.stickyScore(3, false, 0.75), 1e-9);
        assertEquals(3, SilentAuraMath.stickyScore(3, true, -1), 1e-9);
    }

    @Test
    void cooldownAndExtraDelayFollowTheBar() {
        assertEquals(500, SilentAuraMath.remainingCooldownMs(0, 10), 1e-9);
        assertEquals(250, SilentAuraMath.remainingCooldownMs(0.5, 10), 1e-9);
        assertEquals(0, SilentAuraMath.remainingCooldownMs(1, 10), 1e-9);
        assertEquals(0, SilentAuraMath.remainingCooldownMs(2, 10), 1e-9);

        long now = 1_000_000_000L;
        // zero delay: ready as soon as the bar is full
        assertTrue(SilentAuraMath.extraDelayReady(1, 10, 0, 0, now));
        assertFalse(SilentAuraMath.extraDelayReady(0.99, 10, 0, 0, now));
        // positive delay: waits after the bar is full
        assertFalse(SilentAuraMath.extraDelayReady(1, 10, 100, 0, now));
        assertFalse(SilentAuraMath.extraDelayReady(1, 10, 100, now - 50_000_000L, now));
        assertTrue(SilentAuraMath.extraDelayReady(1, 10, 100, now - 100_000_000L, now));
        // negative delay: clicks before the bar is full
        assertTrue(SilentAuraMath.extraDelayReady(0.5, 10, -300, 0, now)); // 250 ms left, 300 allowed
        assertFalse(SilentAuraMath.extraDelayReady(0.5, 10, -200, 0, now)); // 250 ms left, only 200 allowed
        assertTrue(SilentAuraMath.extraDelayReady(0.9, 10, -100, 0, now)); // 50 ms left
    }

    @Test
    void earlyChargeIsBelowFullButNotTooWeak() {
        assertFalse(SilentAuraMath.earlyCharge(0.79));
        assertTrue(SilentAuraMath.earlyCharge(0.8));
        assertTrue(SilentAuraMath.earlyCharge(0.95));
        assertFalse(SilentAuraMath.earlyCharge(0.999));
        assertFalse(SilentAuraMath.earlyCharge(1));
    }

    @Test
    void hoverAndFirstHitWaitsUseTheirWindows() {
        long now = 1_000_000_000L;
        assertFalse(SilentAuraMath.mouseOverReady(0, now, 100));
        assertFalse(SilentAuraMath.mouseOverReady(now - 50_000_000L, now, 100));
        assertTrue(SilentAuraMath.mouseOverReady(now - 100_000_000L, now, 100));
        assertTrue(SilentAuraMath.mouseOverReady(now - 1_000_000L, now, 0));
        assertTrue(SilentAuraMath.mouseOverReady(now - 1_000_000L, now, -5)); // a negative delay is no delay

        assertTrue(SilentAuraMath.selectFirstReady(7, 7, 0, 100));
        assertTrue(SilentAuraMath.selectFirstReady(7, 7, 100, 100));
        assertFalse(SilentAuraMath.selectFirstReady(7, 7, 101, 100));
        assertFalse(SilentAuraMath.selectFirstReady(7, 8, 10, 100));
        assertFalse(SilentAuraMath.selectFirstReady(7, 7, -1, 100));
    }

    @Test
    void cpsGapStaysInsideTheSetRange() {
        long slow = SilentAuraMath.cpsGapNanos(8, 12, 0);
        long fast = SilentAuraMath.cpsGapNanos(8, 12, 1);
        assertEquals(125_000_000L, slow);
        assertEquals(83_333_333L, fast);
        assertTrue(fast < slow);
        // a hand-edited range is clamped and ordered
        assertEquals(1_000_000_000L, SilentAuraMath.cpsGapNanos(0, 0, 0.5));
        assertEquals(50_000_000L, SilentAuraMath.cpsGapNanos(20, 20, 0.5));
        assertEquals(SilentAuraMath.cpsGapNanos(8, 12, 0.5), SilentAuraMath.cpsGapNanos(12, 8, 0.5));
        assertTrue(SilentAuraMath.cpsGapNanos(8, 12, -1) >= 83_333_333L);
        assertTrue(SilentAuraMath.cpsGapNanos(8, 12, 2) <= 125_000_000L);
    }

    @Test
    void threatScoreRisesWithDanger() {
        assertEquals(0, SilentAuraMath.threatScore(0, 0, 0, false), 1e-9);
        assertTrue(SilentAuraMath.threatScore(10, 20, 5, false) > SilentAuraMath.threatScore(5, 20, 5, false));
        assertTrue(SilentAuraMath.threatScore(10, 20, 5, true) > SilentAuraMath.threatScore(10, 20, 5, false));
        assertTrue(SilentAuraMath.threatScore(-5, -5, -5, false) >= 0);
    }

    @Test
    void critRuleMatchesTheGameAndTheLegacySprintException() {
        assertTrue(SilentAuraMath.crit(false, true, false, false, false, false, false, false, false));
        assertFalse(SilentAuraMath.crit(true, true, false, false, false, false, false, false, false));
        assertFalse(SilentAuraMath.crit(false, false, false, false, false, false, false, false, false));
        assertFalse(SilentAuraMath.crit(false, true, true, false, false, false, false, false, false));
        assertFalse(SilentAuraMath.crit(false, true, false, true, false, false, false, false, false));
        assertFalse(SilentAuraMath.crit(false, true, false, false, true, false, false, false, false));
        assertTrue(SilentAuraMath.crit(false, true, false, false, true, true, false, false, false));
        assertFalse(SilentAuraMath.crit(false, true, false, false, false, false, true, false, false));
        assertFalse(SilentAuraMath.crit(false, true, false, false, false, false, false, true, false));
        assertFalse(SilentAuraMath.crit(false, true, false, false, false, false, false, false, true));
        assertTrue(SilentAuraMath.airCritAllowed(false, false, false));
        assertTrue(SilentAuraMath.airCritAllowed(true, true, false));
        assertTrue(SilentAuraMath.airCritAllowed(true, false, true));
        assertFalse(SilentAuraMath.airCritAllowed(true, false, false));
    }

    @Test
    void itemWordsAreNormalisedAndMaceBypassNeedsBoth() {
        assertEquals("swords", SilentAuraMath.normalizeItemToken("  SWORDS "));
        assertEquals("diamond_sword", SilentAuraMath.normalizeItemToken("minecraft:diamond sword"));
        assertEquals("diamond_sword", SilentAuraMath.normalizeItemToken("Diamond Sword"));
        assertEquals("", SilentAuraMath.normalizeItemToken(null));
        assertTrue(SilentAuraMath.maceBypass(true, true));
        assertFalse(SilentAuraMath.maceBypass(true, false));
        assertFalse(SilentAuraMath.maceBypass(false, true));
    }
}
