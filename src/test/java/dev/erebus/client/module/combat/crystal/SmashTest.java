package dev.erebus.client.module.combat.crystal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SmashTest {
    @Test
    void aSmashHitsForItsWholeFall() {
        // 12 blocks with Density V: 6 base, 12 + 10 + 4 for the fall, 2.5 a block for Density
        assertEquals(62, WeaponMath.f(6, 1, false, 12, 5, 0), 1e-4);
        assertEquals(93, WeaponMath.f(6, 1, true, 12, 5, 0), 1e-4); // a crit multiplies the fall too
    }

    @Test
    void theFallCountsInFullOnAnEmptyBar() {
        assertEquals(6 * 0.2 + 56, WeaponMath.f(6, 0, false, 12, 5, 0), 1e-4);
    }

    @Test
    void anythingElseIsAnOrdinaryHit() {
        assertEquals(6, WeaponMath.f(6, 1, false, 0, 5, 0), 1e-4);
        assertEquals(8 * 1.5 + 3, WeaponMath.f(8, 1, true, 0, 0, 3), 1e-4);
        assertEquals(8 * 0.4 + 1.5, WeaponMath.f(8, 0.5f, false, 0, 0, 3), 1e-4);
    }

    @Test
    void aSmashKeepsTheAuraGoingForTwoMoreHurtTimes() {
        assertEquals(15, Smash.window(15, false));
        assertTrue(Smash.window(15, true) >= 2 * LatePlacing.HURT_TICKS + 2);
        assertEquals(60, Smash.window(60, true)); // a longer setting stays
    }

    @Test
    void aWindBurstSmashStartsNothing() {
        assertTrue(Smash.chains(false, 0));
        assertTrue(Smash.chains(true, 0));
        assertFalse(Smash.chains(true, 1));
        assertTrue(Smash.chains(false, 3)); // not a smash: nothing throws you up
    }

    @Test
    void aSmashsLiftGetsLongerToShow() {
        assertEquals(2, Smash.liftGrace(false));
        assertEquals(5, Smash.liftGrace(true)); // measured at 90 ms each: seen up to 3 ticks past both pings
    }

    @Test
    void aSmashLeavesTimeForAFarTurn() {
        assertEquals(75, Smash.maxTurn(75, false));
        assertEquals(180, Smash.maxTurn(75, true)); // you land on top of them, looking straight down
    }
}
