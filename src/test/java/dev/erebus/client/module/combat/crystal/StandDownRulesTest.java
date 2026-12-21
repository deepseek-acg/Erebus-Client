package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: a weapon draw only stands Crystal Aura down for an opponent within 5 blocks and less than a block above. */
class StandDownRulesTest {

    @Test
    void closeOpponentAtOrBelowThePlayerStandsDown() {
        assertTrue(StandDownRules.standDownFor(3.0, 0.0), "same level");
        assertTrue(StandDownRules.standDownFor(5.0, 0.0), "exactly 5 blocks away is still in the rule");
        assertTrue(StandDownRules.standDownFor(2.0, 0.999), "just under a block above");
        assertTrue(StandDownRules.standDownFor(4.0, -1.5), "below the player");
        assertTrue(StandDownRules.standDownFor(0.0, 0.0), "touching");
    }

    @Test
    void opponentBeyondFiveBlocksDoesNotStandDown() {
        assertFalse(StandDownRules.standDownFor(5.001, 0.0), "past 5 blocks");
        assertFalse(StandDownRules.standDownFor(6.0, 0.0));
        assertFalse(StandDownRules.standDownFor(12.0, -2.0));
    }

    @Test
    void opponentABlockOrMoreAboveDoesNotStandDown() {
        assertFalse(StandDownRules.standDownFor(2.0, 1.0), "a block or more above");
        assertFalse(StandDownRules.standDownFor(1.0, 2.5));
        assertFalse(StandDownRules.standDownFor(5.0, 1.0), "both at the edge");
    }

    @Test
    void invalidMeasurementsDoNotStandDown() {
        assertFalse(StandDownRules.standDownFor(Double.NaN, 0.0));
        assertFalse(StandDownRules.standDownFor(2.0, Double.NaN));
        assertFalse(StandDownRules.standDownFor(Double.POSITIVE_INFINITY, 0.0));
    }

    @Test
    void aDrawIsForTheOpponentBeingWorkedOnFirst() {
        assertEquals("spot", StandDownRules.drawFor("spot", "hit", true, () -> "near"));
        assertEquals("spot", StandDownRules.drawFor("spot", null, false, () -> "near"));
    }

    @Test
    void theHitOpponentOnlyCountsWhileTheHitWindowIsOpen() {
        assertEquals("hit", StandDownRules.drawFor(null, "hit", true, () -> "near"));
        assertEquals("near", StandDownRules.drawFor(null, "hit", false, () -> "near"),
                "someone hit long ago says nothing about who the weapon is for now");
    }

    @Test
    void otherwiseADrawIsForTheNearestOpponentIfThereIsOne() {
        assertEquals("near", StandDownRules.drawFor(null, null, true, () -> "near"));
        assertNull(StandDownRules.drawFor(null, "hit", false, () -> null));
    }
}
