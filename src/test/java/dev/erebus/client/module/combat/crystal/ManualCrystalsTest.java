package dev.erebus.client.module.combat.crystal;

import dev.erebus.client.module.combat.crystal.ManualCrystals.Action;
import dev.erebus.client.module.combat.crystal.ManualCrystals.Look;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when a manual session runs, what it does with what the crosshair is on, and when right-click is held back. */
class ManualCrystalsTest {
    private static final Look CRYSTAL = new Look(true, false, false, false, false);
    private static final Look BASE = new Look(false, true, true, false, false);
    private static final Look FULL_BASE = new Look(false, true, false, false, false);
    private static final Look STONE = new Look(false, false, false, true, false);
    private static final Look BLOCKED_STONE = new Look(false, false, false, false, false);
    private static final Look CHEST = new Look(false, false, false, false, true);

    // ---- decide

    @Test
    void aCrystalUnderTheCrosshairIsBroken() {
        assertEquals(Action.BREAK, ManualCrystals.decide(CRYSTAL, true, true, true));
        assertEquals(Action.BREAK, ManualCrystals.decide(CRYSTAL, true, false, false), "needs no obsidian and no rest");
        assertEquals(Action.BREAK, ManualCrystals.decide(CRYSTAL, false, false, false),
                "the last crystal is broken too");
    }

    @Test
    void aBaseTakesACrystalOnlyWhereOneFits() {
        assertEquals(Action.CRYSTAL, ManualCrystals.decide(BASE, true, false, false), "needs no obsidian and no rest");
        assertEquals(Action.NONE, ManualCrystals.decide(BASE, false, true, true), "no crystals");
        assertEquals(Action.NONE, ManualCrystals.decide(FULL_BASE, true, true, true), "something is in the way");
    }

    @Test
    void aBaseNeverGetsObsidianAgainstIt() {
        Look odd = new Look(false, true, false, true, false);
        assertEquals(Action.NONE, ManualCrystals.decide(odd, true, true, true), "there already is a base");
    }

    @Test
    void anotherSolidBlockGetsObsidian() {
        assertEquals(Action.OBSIDIAN, ManualCrystals.decide(STONE, true, true, true));
        assertEquals(Action.NONE, ManualCrystals.decide(STONE, true, false, true), "no obsidian");
        assertEquals(Action.NONE, ManualCrystals.decide(STONE, false, true, true), "no crystal to put on it");
        assertEquals(Action.NONE, ManualCrystals.decide(STONE, true, true, false), "knocked off the base a moment ago");
        assertEquals(Action.NONE, ManualCrystals.decide(BLOCKED_STONE, true, true, true), "it doesn't fit");
    }

    @Test
    void aBlockWithItsOwnRightClickAndTheAirGetNothing() {
        assertEquals(Action.NONE, ManualCrystals.decide(CHEST, true, true, true));
        assertEquals(Action.NONE, ManualCrystals.decide(new Look(false, false, false, true, true), true, true, true));
        assertEquals(Action.NONE, ManualCrystals.decide(Look.NOTHING, true, true, true));
    }

    // ---- the rest before a new block

    @Test
    void aNewBlockWaitsFiveTicksOffTheBaseAfterACrystal() {
        assertFalse(ManualCrystals.obsidianRested(100, 100, 90), "clicked this tick");
        assertFalse(ManualCrystals.obsidianRested(104, 100, 90));
        assertTrue(ManualCrystals.obsidianRested(105, 100, 90));
        assertFalse(ManualCrystals.obsidianRested(105, 100, 103), "back on the base in between: counted from there");
        assertTrue(ManualCrystals.obsidianRested(108, 100, 103));
    }

    @Test
    void theFirstBlockOfASessionWaitsForNothing() {
        assertTrue(ManualCrystals.obsidianRested(3, ManualCrystals.NEVER, ManualCrystals.NEVER));
    }

    // ---- the session

    @Test
    void aSessionStartsOnSomethingItCanWork() {
        assertTrue(ManualCrystals.starts(false, CRYSTAL, true, false));
        assertTrue(ManualCrystals.starts(true, BASE, true, false));
        assertTrue(ManualCrystals.starts(true, FULL_BASE, true, false), "a full base may clear any moment");
        assertTrue(ManualCrystals.starts(true, STONE, true, true));
        assertTrue(ManualCrystals.starts(true, BLOCKED_STONE, true, true), "a block, though nothing fits yet");
    }

    @Test
    void theGameKeepsItsRightClickWhereASessionCouldDoNothing() {
        assertFalse(ManualCrystals.starts(true, CHEST, true, true), "a chest opens");
        assertFalse(ManualCrystals.starts(false, Look.NOTHING, true, true), "nothing in reach");
        assertFalse(ManualCrystals.starts(true, STONE, true, false), "no obsidian for a bare block");
        for (Look l : new Look[]{CRYSTAL, BASE, STONE}) {
            assertFalse(ManualCrystals.starts(true, l, false, true), "no crystals");
        }
    }

    @Test
    void aSessionLastsWhileRightClickIsHeldWithCrystals() {
        assertTrue(ManualCrystals.runs(false, true, false, false, true, true), "starts");
        assertFalse(ManualCrystals.runs(false, true, false, false, true, false), "nothing to start on");
        assertTrue(ManualCrystals.runs(true, true, false, false, true, false),
                "goes on with the crosshair off the block");
        assertFalse(ManualCrystals.runs(true, false, false, false, true, true), "let go, or no sword");
        assertFalse(ManualCrystals.runs(true, true, true, false, true, true), "using an item");
        assertFalse(ManualCrystals.runs(true, true, false, true, true, true), "a screen is open");
        assertFalse(ManualCrystals.runs(true, true, false, false, false, true), "out of crystals");
        assertFalse(ManualCrystals.runs(false, true, true, false, true, true), "never starts over an item in use");
    }

    // ---- the game's own right-click

    @Test
    void rightClickIsHeldBackOnlyDuringASession() {
        assertTrue(ManualCrystals.suppressUse(true, false, false, false));
        assertTrue(ManualCrystals.suppressUse(true, false, false, true));
        assertFalse(ManualCrystals.suppressUse(false, false, false, false), "no session: chest, no crystals, no sword");
        assertFalse(ManualCrystals.suppressUse(false, false, false, true));
        assertFalse(ManualCrystals.suppressUse(true, true, false, true), "eating or blocking");
    }

    @Test
    void anotherModulesHandsKeepTheirRightClick() {
        assertFalse(ManualCrystals.suppressUse(true, false, true, false), "their item is in hand: a shield goes up");
        assertTrue(ManualCrystals.suppressUse(true, false, true, true), "our obsidian or crystal still is: not placed");
    }
}
