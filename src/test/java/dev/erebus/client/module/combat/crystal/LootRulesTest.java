package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: which dropped items are someone's loot, how long they count, and which blasts reach them. */
class LootRulesTest {
    @Test
    void whatFallsWhereSomeoneDiedIsLoot() {
        assertTrue(LootRules.dropped(0, 1.0));
        assertTrue(LootRules.dropped(5, 4.0));
        // the items can reach us just before the word of the death does
        assertTrue(LootRules.dropped(-2, 1.0));
    }

    @Test
    void whatLayThereBeforeOrComesLaterIsNot() {
        assertFalse(LootRules.dropped(-20, 1.0));
        assertFalse(LootRules.dropped(LootRules.DROP_WINDOW + 1, 1.0));
        assertFalse(LootRules.dropped(3, LootRules.DROP_RADIUS + 1));
    }

    @Test
    void rubbleFromTheBlastIsNotLoot() {
        assertFalse(LootRules.worthKeeping(true, 3, 64));
        assertTrue(LootRules.worthKeeping(true, 48, 64)); // a stack of obsidian
        assertTrue(LootRules.worthKeeping(true, 1, 1)); // a shulker box
        assertTrue(LootRules.worthKeeping(false, 1, 64)); // a golden apple, a crystal
        assertTrue(LootRules.worthKeeping(false, 1, 1)); // a sword
    }

    @Test
    void aBlastReachesTwiceItsPower() {
        assertTrue(LootRules.reaches(11.9 * 11.9, 6f));
        assertFalse(LootRules.reaches(13.0 * 13.0, 6f));
        assertTrue(LootRules.reaches(9.9 * 9.9, 5f));
        assertFalse(LootRules.reaches(11.0 * 11.0, 5f));
    }

    @Test
    void theSpotItselfCountsOnlyUntilTheItemsAreHere() {
        assertTrue(LootRules.spotCounts(0, 600));
        assertTrue(LootRules.spotCounts(LootRules.DROP_WINDOW, 600));
        assertFalse(LootRules.spotCounts(LootRules.DROP_WINDOW + 1, 600));
        assertFalse(LootRules.spotCounts(15, 10));
    }
}
