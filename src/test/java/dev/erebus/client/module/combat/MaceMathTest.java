package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the mace's smash gate, its fall bonus, Density and the critical multiplier. */
class MaceMathTest {
    @Test
    void smashNeedsAFallOverOneAndAHalfBlocksAndBothFeetOffTheGround() {
        assertFalse(MaceMath.smash(false, false, false, false, 1.5)); // exactly 1.5 is not enough
        assertTrue(MaceMath.smash(false, false, false, false, 1.51));
        assertFalse(MaceMath.smash(true, false, false, false, 4));
        assertFalse(MaceMath.smash(false, true, false, false, 4));   // gliding
        assertFalse(MaceMath.smash(false, false, true, false, 4));   // Slow Falling
        assertFalse(MaceMath.smash(false, false, false, true, 4));   // flying
    }

    @Test
    void theServersFallResetsOnARiseAndGrowsOnADescent() {
        assertEquals(3.4, MaceMath.serverFall(3.0, -0.4, false, false), 1e-9);
        assertEquals(0, MaceMath.serverFall(3.0, 0.4, false, false), 1e-9); // a Wind Burst bounce: the client keeps its 3.0
        assertEquals(0, MaceMath.serverFall(3.0, -0.4, true, false), 1e-9); // landing
        assertEquals(0, MaceMath.serverFall(0, 0, false, false), 1e-9);
        assertEquals(1.2, MaceMath.serverFall(1.0, -0.2, false, false), 1e-9);
    }

    @Test
    void aShallowGlideIsClampedToOneBlock() {
        assertEquals(1.0, MaceMath.serverFall(3.0, -0.4, false, true), 1e-9);
        assertEquals(1.6, MaceMath.serverFall(1.0, -0.6, false, true), 1e-9); // steeper than half a block: the clamp is off
        assertEquals(3.4, MaceMath.serverFall(3.0, -0.4, false, false), 1e-9); // not gliding: no clamp
    }

    @Test
    void aSmashIsPossibleWithoutAFallButNeedsBothFeetOffTheGround() {
        assertTrue(MaceMath.possible(false, false, false, false));
        assertFalse(MaceMath.possible(true, false, false, false));
        assertFalse(MaceMath.possible(false, true, false, false));
        assertFalse(MaceMath.possible(false, false, true, false));
        assertFalse(MaceMath.possible(false, false, false, true));
    }

    @Test
    void theFallBonusGrowsInSteps() {
        assertEquals(0, MaceMath.bonus(0, 0), 1e-9);
        assertEquals(6, MaceMath.bonus(1.5, 0), 1e-9);
        assertEquals(12, MaceMath.bonus(3, 0), 1e-9);   // 4 a block to 3
        assertEquals(16, MaceMath.bonus(5, 0), 1e-9);   // then 2 a block
        assertEquals(22, MaceMath.bonus(8, 0), 1e-9);
        assertEquals(24, MaceMath.bonus(10, 0), 1e-9);  // then 1 a block
        assertEquals(34, MaceMath.bonus(20, 0), 1e-9);
    }

    @Test
    void densityAddsHalfADamagePerLevelPerBlock() {
        assertEquals(49, MaceMath.bonus(10, 5), 1e-9); // 24 + 0.5 * 5 * 10
    }

    @Test
    void aCritMultipliesTheBaseAndTheBonus() {
        assertEquals(18, MaceMath.hit(3, 0, false), 1e-9);
        assertEquals(27, MaceMath.hit(3, 0, true), 1e-9);
        assertEquals(82.5, MaceMath.hit(10, 5, true), 1e-9);
    }

    @Test
    void aPartialBarScalesOnlyTheBaseDamage() {
        assertEquals(18, MaceMath.hit(3, 0, false, 1), 1e-9);    // full bar: 6 + the 12 bonus
        assertEquals(13.2, MaceMath.hit(3, 0, false, 0), 1e-9);  // 6 * 0.2 + 12: the bonus is not scaled
        assertEquals(14.4, MaceMath.hit(3, 0, false, 0.5), 1e-9); // 6 * 0.4 + 12
        assertEquals(19.8, MaceMath.hit(3, 0, true, 0), 1e-9);   // a crit multiplies base and bonus
        assertEquals(13.2, MaceMath.hit(3, 0, false, -1), 1e-9); // the bar is clamped to 0..1
        assertEquals(18, MaceMath.hit(3, 0, false, 2), 1e-9);
    }

    @Test
    void aSwapOnTheHitUsesTheHeldItemsDamageChargeAndCrit() {
        // a charged netherite sword (8) swapped to the mace on the hit after a 10-block fall: (8 + 24) * 1.5
        assertEquals(48, MaceMath.hit(10, 0, true, 1, 8), 1e-9);
        // the same fall with a mace picked 12 ticks earlier: 12 of its 33-tick bar, no crit
        double bar = 12 / 33.0;
        assertEquals(6 * (0.2 + 0.8 * bar * bar) + 24, MaceMath.hit(10, 0, false, bar, 6), 1e-9);
        assertEquals(MaceMath.hit(3, 0, false, 0.5), MaceMath.hit(3, 0, false, 0.5, MaceMath.MACE_DAMAGE), 1e-9);
        assertEquals(12.2, MaceMath.hit(3, 0, false, 0, 1), 1e-9);   // an empty hand: 1 * 0.2 + 12
        assertEquals(12 + 1.2, MaceMath.hit(3, 0, false, 0, Double.NaN), 1e-9); // a broken attribute reads as the mace's
    }

    /** These are the helper's own guards, not the game's: in game neither the fall nor a level can be negative. */
    @Test
    void nothingCanGoNegative() {
        assertEquals(6, MaceMath.hit(-4, 0, false), 1e-9);  // no fall bonus, just the base
        assertEquals(20, MaceMath.hit(4, -5, false), 1e-9); // the fall bonus still counts
        assertEquals(0, MaceMath.bonus(-4, 5), 1e-9);
        assertEquals(14, MaceMath.bonus(4, -5), 1e-9);
        assertTrue(MaceMath.hit(-4, -5, false) >= 0);
    }

    @Test
    void aHitInTheHurtCooldownCountsOnlyAboveTheLastOne() {
        assertTrue(MaceMath.landsThroughCooldown(0, 5, 34), "the cooldown is over");
        assertFalse(MaceMath.landsThroughCooldown(2, 6, 34), "a little smash just after a big one does nothing");
        assertTrue(MaceMath.landsThroughCooldown(2, 40, 34), "a bigger one does the difference");
        assertTrue(MaceMath.landsThroughCooldown(5, 6, 0), "someone else's hit, size unknown: worth a try");
    }
}
