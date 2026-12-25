package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: which hand Crystal Aura breaks with so a hotbar crystal can be placed in the break's own tick. */
class BreakHandTest {
    @Test
    void hotbarCrystalIsHeldForTheBreakWhenThatKeepsThePlaceInTheSameTick() {
        // sword in the main hand breaks, crystals are only in hotbar slot 4, Crystal optimizer active with settle 0
        assertEquals(4, BreakHand.slot(true, false, false, 4, true, true));
    }

    @Test
    void keepsTheMainHandWhenThePlaceDoesNotNeedAHotbarSwap() {
        // offhand crystals: a passive main hand keeps the weapon for the break and the place still goes out
        assertEquals(-1, BreakHand.slot(true, false, true, 4, true, true));
        // crystals already in the main hand: it is both the breaker and the placer
        assertEquals(-1, BreakHand.slot(true, true, false, 4, true, true));
    }

    @Test
    void keepsTheMainHandWhenTheTickCannotHoldBothClicks() {
        // Settle time above 0, or Crystal optimizer off: the place is a later tick anyway, so a hotbar swap fits there
        assertEquals(-1, BreakHand.slot(true, false, false, 4, true, false));
    }

    @Test
    void keepsTheMainHandWhenTheCrystalStackCannotBreak() {
        // Weakness leaves the crystal stack with zero damage: it would not break the crystal
        assertEquals(-1, BreakHand.slot(true, false, false, 4, false, true));
        // no crystals in the hotbar
        assertEquals(-1, BreakHand.slot(true, false, false, -1, true, true));
        // main hand cannot break at all: the anti-weakness path decides, not this rule
        assertEquals(-1, BreakHand.slot(false, false, false, 4, true, true));
    }
}
