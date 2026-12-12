package dev.erebus.client.module.combat.pot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: splash healing as vanilla 1.21.11 computes it, the heal plan, buff refresh and the Gaussian timing. */
class PotMathTest {
    @Test
    void splashAtYourFeetHealsInFull() {
        assertEquals(4, PotMath.heal(0, PotMath.proximity(0)));  // Healing
        assertEquals(8, PotMath.heal(1, PotMath.proximity(0)));  // Healing II
        assertEquals(4, PotMath.heal(1, PotMath.proximity(2)));  // two blocks off: half
        assertEquals(0, PotMath.heal(1, PotMath.proximity(4)));  // out of reach
        assertEquals(3, PotMath.heal(0, PotMath.proximity(1)));  // one block off: (int) (0.75 * 4 + 0.5) = 3
    }

    @Test
    void proximityIsClamped() {
        assertEquals(1, PotMath.proximity(-1), 1e-9);
        assertEquals(0, PotMath.proximity(9), 1e-9);
        assertEquals(0.75, PotMath.proximity(1), 1e-9);
    }

    @Test
    void enoughPotionsToGetBackUp() {
        assertEquals(2, PotMath.potionsToReach(6, 20, 8, 3));  // 14 missing: two Healing II
        assertEquals(3, PotMath.potionsToReach(2, 20, 8, 3));  // 18 missing, capped at three
        assertEquals(1, PotMath.potionsToReach(19, 20, 8, 3)); // a little missing: still one (the threshold was hit)
        assertEquals(1, PotMath.potionsToReach(25, 20, 8, 3)); // target below health: one
        assertEquals(0, PotMath.potionsToReach(6, 20, 8, 0));
        assertEquals(1, PotMath.potionsToReach(6, 20, 0, 3));
    }

    @Test
    void buffsAreDueBeforeTheyRunOut() {
        assertTrue(PotMath.due(-1, false, 3));     // no effect at all
        assertTrue(PotMath.due(60, false, 3));     // exactly 3 s left
        assertFalse(PotMath.due(61, false, 3));
        assertFalse(PotMath.due(-1, true, 3));     // infinite (beacon): never
        assertTrue(PotMath.due(0, false, 0));
    }

    @Test
    void gaussianStaysInsideTheRange() {
        assertEquals(150, PotMath.gaussianIn(100, 200, 0), 1e-9);
        assertEquals(175, PotMath.gaussianIn(100, 200, 1), 1e-9);    // one deviation = a quarter of the width
        assertEquals(200, PotMath.gaussianIn(100, 200, 9), 1e-9);    // clamped
        assertEquals(100, PotMath.gaussianIn(200, 100, -9), 1e-9);   // ends given either way round
        assertEquals(80, PotMath.gaussianIn(80, 80, 3), 1e-9);
    }

    @Test
    void ticksRoundAtRandomByTheRemainder() {
        assertEquals(1, PotMath.ticks(75, 0.6));
        assertEquals(2, PotMath.ticks(75, 0.4));
        assertEquals(2, PotMath.ticks(100, 0.0));
        assertEquals(2, PotMath.ticks(100, 0.999));
        assertEquals(0, PotMath.ticks(-20, 0.0));
    }

    @Test
    void throwsOnceFarEnoughDown() {
        assertTrue(PotMath.lowEnough(85f, 80f));
        assertTrue(PotMath.lowEnough(80f, 80f));
        assertFalse(PotMath.lowEnough(79.5f, 80f));
    }

    @Test
    void aPlayerHitStopsItForFiveSeconds() {
        assertTrue(PotMath.recentlyAttacked(0, 0));
        assertTrue(PotMath.recentlyAttacked(100, 0));
        assertFalse(PotMath.recentlyAttacked(101, 0));
        assertFalse(PotMath.recentlyAttacked(5, -1000)); // nothing seen yet
        assertFalse(PotMath.recentlyAttacked(5, 5000)); // a new player after a respawn counts from 0
        assertTrue(PotMath.recentlyAttacked(60, 0, 60));
        assertFalse(PotMath.recentlyAttacked(61, 0, 60));
    }

    @Test
    void aSwingInReachAndFacingYouIsAnAttack() {
        assertTrue(PotMath.swingingAtYou(3.0, 0, 0.9));
        assertTrue(PotMath.swingingAtYou(PotMath.SWING_REACH, -1, 0.6));
        assertFalse(PotMath.swingingAtYou(4.6, 0, 0.9)); // out of reach
        assertFalse(PotMath.swingingAtYou(3.0, 3, 0.9));  // the swing is over
        assertFalse(PotMath.swingingAtYou(3.0, 0, 0.4));  // facing away
    }

    @Test
    void aDrawnWeaponOrACrystalNearbyIsAnAttack() {
        assertTrue(PotMath.drawingAtYou(20, 0.99));
        assertFalse(PotMath.drawingAtYou(20, 0.9));     // not pointed at you
        assertFalse(PotMath.drawingAtYou(45, 0.99));    // out of range
        assertTrue(PotMath.crystalAtYou(6, 0.8));
        assertFalse(PotMath.crystalAtYou(6, 0.5));      // looking away
        assertFalse(PotMath.crystalAtYou(13, 0.8));     // too far to set one off at you
    }
}
