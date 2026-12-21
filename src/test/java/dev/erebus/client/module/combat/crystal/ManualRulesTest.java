package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when Manual mode drives, how Manual override silences normal activation, and that normal activation is unchanged. */
class ManualRulesTest {

    @Test
    void manualModeNeedsRightClickAndASword() {
        assertFalse(ManualRules.manualHeld(false, false, true, true), "off");
        assertFalse(ManualRules.manualHeld(true, false, false, true), "no right-click");
        assertFalse(ManualRules.manualHeld(true, false, true, false), "no sword");
        assertTrue(ManualRules.manualHeld(true, false, true, true), "manual + right-click + sword");
    }

    @Test
    void manualOverrideAloneEnablesManualBehaviour() {
        assertTrue(ManualRules.manualHeld(false, true, true, true), "override is not a dead toggle");
        assertTrue(ManualRules.manualHeld(true, true, true, true), "both on");
        assertFalse(ManualRules.manualHeld(false, true, true, false), "still needs a sword");
        assertFalse(ManualRules.manualHeld(false, true, false, true), "still needs right-click");
    }

    @Test
    void manualHeldRunsAsAlwaysNotAHitMode() {
        for (boolean chain : new boolean[]{false, true}) {
            for (boolean borrowed : new boolean[]{false, true}) {
                assertTrue(ManualRules.act("Always", true, false, "After a hit", chain, borrowed));
                assertFalse(ManualRules.act("After a hit", true, false, "After a hit", chain, borrowed));
                assertFalse(ManualRules.act("Hold key", true, false, "Hold key", chain, borrowed));
                assertFalse(ManualRules.act(null, true, false, "After a hit", chain, borrowed));
            }
        }
    }

    @Test
    void manualOverrideSilencesNormalAndChainedActivation() {
        for (String activation : new String[]{"After a hit", "Always", "Hold key"}) {
            for (boolean chain : new boolean[]{false, true}) {
                for (boolean borrowed : new boolean[]{false, true}) {
                    String where = activation + " chain=" + chain + " borrowed=" + borrowed;
                    assertFalse(ManualRules.act("Always", false, true, activation, chain, borrowed), where);
                    assertFalse(ManualRules.act("After a hit", false, true, activation, chain, borrowed), where);
                    assertFalse(ManualRules.act("Hold key", false, true, activation, chain, borrowed), where);
                }
            }
        }
    }

    @Test
    void withoutOverrideNormalActivationAndChainsStillApply() {
        assertTrue(ManualRules.act("Always", false, false, "Always", false, false));
        assertFalse(ManualRules.act("After a hit", false, false, "Always", false, false));
        assertFalse(ManualRules.act("Hold key", false, false, "Always", false, false));

        assertTrue(ManualRules.act("After a hit", false, false, "After a hit", false, false));
        assertFalse(ManualRules.act("Always", false, false, "After a hit", false, false));
        assertFalse(ManualRules.act("Hold key", false, false, "After a hit", false, false));

        assertTrue(ManualRules.act("Hold key", false, false, "Hold key", false, false));
        assertFalse(ManualRules.act("Always", false, false, "Hold key", false, false));
        assertFalse(ManualRules.act("After a hit", false, false, "Hold key", false, false));

        // a chained hit crystal (or a borrowed aura) runs as After a hit, whatever Activation says
        for (boolean chain : new boolean[]{false, true}) {
            for (boolean borrowed : new boolean[]{false, true}) {
                if (!chain && !borrowed) continue;
                String where = "chain=" + chain + " borrowed=" + borrowed;
                assertTrue(ManualRules.act("After a hit", false, false, "Always", chain, borrowed), where);
                assertFalse(ManualRules.act("Always", false, false, "Always", chain, borrowed), where);
                assertFalse(ManualRules.act("Hold key", false, false, "Hold key", chain, borrowed), where);
                assertTrue(ManualRules.act("After a hit", false, false, "Hold key", chain, borrowed), where);
            }
        }
    }

    @Test
    void suppressUseHoldsBackVanillaButYieldsWhileUsingAnItem() {
        assertTrue(ManualRules.suppressUse(true, false, true, true, false), "manual mode drives");
        assertTrue(ManualRules.suppressUse(false, true, true, true, false), "override enables manual behaviour");
        assertFalse(ManualRules.suppressUse(true, false, true, true, true), "using an item keeps the use key");
        assertFalse(ManualRules.suppressUse(false, true, true, true, true), "using an item keeps the use key with override");
        assertFalse(ManualRules.suppressUse(false, false, true, true, false), "off");
        assertFalse(ManualRules.suppressUse(true, false, false, true, false), "no right-click");
        assertFalse(ManualRules.suppressUse(true, false, true, false, false), "no sword");
    }

    @Test
    void chainingIsRefusedOnlyWithManualOverride() {
        assertTrue(ManualRules.chainAllowed(false), "normal activation may chain");
        assertFalse(ManualRules.chainAllowed(true), "Manual override allows only manual mode");
    }

    @Test
    void aStaleOwnSlotWithoutThePlayersSlotIsNotOurSwap() {
        assertTrue(ManualRules.ownSwap(true, true, true), "the aura picked the selected slot and knows the player's slot");
        assertFalse(ManualRules.ownSwap(true, false, true), "player slot forgotten: the hand would read as obsidian or a crystal");
        assertFalse(ManualRules.ownSwap(true, true, false), "the player picked another slot");
        assertFalse(ManualRules.ownSwap(false, true, true), "the aura has no picked slot");
    }

    @Test
    void nullArgumentsAreSafe() {
        assertFalse(ManualRules.act(null, false, false, "Always", false, false));
        assertFalse(ManualRules.act("Always", false, false, null, false, false));
        assertFalse(ManualRules.act("After a hit", false, false, null, false, false));
        assertTrue(ManualRules.act("After a hit", false, false, null, true, false));
        assertDoesNotThrow(() -> ManualRules.act(null, false, true, null, true, true));
    }
}
