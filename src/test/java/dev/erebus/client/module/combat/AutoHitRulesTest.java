package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: which pearls Auto Hit Crystal follows and when a landed one may take the hands back from Crystal Aura. */
class AutoHitRulesTest {
    @Test
    void followsTheNextPearlWhileCrystalAuraChainsTheLastHit() {
        assertTrue(AutoHitRules.followNewPearl(false, true, true),
                "Crystal Aura holding the hands for the previous hit must not hide the next pearl");
        assertTrue(AutoHitRules.followNewPearl(false, false, true));
        assertTrue(AutoHitRules.followNewPearl(false, false, false), "hands free");
    }

    @Test
    void leavesPearlsFromOtherModulesAlone() {
        assertFalse(AutoHitRules.followNewPearl(true, false, false), "Auto Pearl Catch owns this pearl");
        assertFalse(AutoHitRules.followNewPearl(true, true, true), "a catch pearl stays ignored even during a chain");
        assertFalse(AutoHitRules.followNewPearl(false, true, false), "another module has the hands");
    }

    @Test
    void aLandedPearlCanTakeTheHandsBackFromCrystalAura() {
        assertTrue(AutoHitRules.canStart(false, false), "hands free");
        assertTrue(AutoHitRules.canStart(true, true), "Crystal Aura's chained hit yields to the next pearl hit");
        assertFalse(AutoHitRules.canStart(true, false), "another module's hands are not taken");
    }
}
