package dev.erebus.client.module.combat.legacy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyCombatTest {
    @Test
    void theLegacyPingRoundsDownSoTheEdgeClickIsNeverEarly() {
        assertEquals(0, LegacyCombat.pingTicks(0));
        assertEquals(1, LegacyCombat.pingTicks(99)); // one tick, not two: an early click is wasted
        assertEquals(2, LegacyCombat.pingTicks(100));
        assertEquals(0, LegacyCombat.pingTicks(-1)); // nothing measured: no guess, so the click is never early
    }

    @Test
    void legacyPotPvpKeepsGoingUnderAttack() {
        assertTrue(LegacyCombat.potsUnderPressure(true));
        assertFalse(LegacyCombat.potsUnderPressure(false));
    }
}
