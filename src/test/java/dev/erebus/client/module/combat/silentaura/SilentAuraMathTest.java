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
    void firstHitWaitUsesItsWindow() {
        assertTrue(SilentAuraMath.selectFirstReady(7, 7, 0, 100));
        assertTrue(SilentAuraMath.selectFirstReady(7, 7, 100, 100));
        assertFalse(SilentAuraMath.selectFirstReady(7, 7, 101, 100));
        assertFalse(SilentAuraMath.selectFirstReady(7, 8, 10, 100));
        assertFalse(SilentAuraMath.selectFirstReady(7, 7, -1, 100));
    }

    @Test
    void threatScoreRisesWithDanger() {
        assertEquals(0, SilentAuraMath.threatScore(0, 0, 0, false), 1e-9);
        assertTrue(SilentAuraMath.threatScore(10, 20, 5, false) > SilentAuraMath.threatScore(5, 20, 5, false));
        assertTrue(SilentAuraMath.threatScore(10, 20, 5, true) > SilentAuraMath.threatScore(10, 20, 5, false));
        assertTrue(SilentAuraMath.threatScore(-5, -5, -5, false) >= 0);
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
