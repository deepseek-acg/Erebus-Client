package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: which crosshair hits can make each cycle action, and what counts as a settled tick. */
class WorkingViewTest {
    private static final BlockPos BASE = new BlockPos(0, 64, 0);

    @Test
    void placingObsidianAcceptsTheChosenFaceOrAnySolidFaceIntoTheBase() {
        assertTrue(WorkingView.matches(WorkingView.Action.BLOCK, false, false, true, false, false, false));
        assertTrue(WorkingView.matches(WorkingView.Action.BLOCK, false, false, false, false, true, false),
                "another solid face that opens into the base cell puts the obsidian there too");
        assertTrue(WorkingView.matches(WorkingView.Action.BLOCK, true, false, true, false, false, false),
                "a replaceable cell clicked directly still works");
        assertTrue(WorkingView.matches(WorkingView.Action.BLOCK, false, false, false, true, false, false),
                "a replaceable base cell accepts any of its faces");
        assertFalse(WorkingView.matches(WorkingView.Action.BLOCK, false, false, false, false, false, false));
        assertFalse(WorkingView.matches(WorkingView.Action.NONE, true, true, true, true, true, true));
    }

    @Test
    void placingACrystalAcceptsAnyFaceOfAValidBase() {
        assertTrue(WorkingView.matches(WorkingView.Action.CRYSTAL, true, false, false, true, false, false));
        assertFalse(WorkingView.matches(WorkingView.Action.CRYSTAL, false, false, false, true, false, false),
                "a cell that is not obsidian or bedrock cannot take a crystal");
        assertFalse(WorkingView.matches(WorkingView.Action.CRYSTAL, true, false, false, false, false, true),
                "a crystal is broken, not placed on");
    }

    @Test
    void breakingAcceptsTheArmedCrystalAnywhereOnItsBox() {
        assertTrue(WorkingView.matches(WorkingView.Action.BREAK, true, true, false, false, false, true));
        assertFalse(WorkingView.matches(WorkingView.Action.BREAK, true, false, false, false, false, true),
                "a crystal that is not the armed one does not count");
        assertFalse(WorkingView.matches(WorkingView.Action.BREAK, true, true, false, false, false, false));
    }

    @Test
    void anySolidNeighbouringFaceThatOpensIntoTheBaseCellCounts() {
        assertTrue(WorkingView.opensIntoBase(BASE.below(), Direction.UP, BASE), "top of the block under the cell");
        assertTrue(WorkingView.opensIntoBase(BASE.west(), Direction.EAST, BASE), "east face of the west neighbour");
        assertTrue(WorkingView.opensIntoBase(BASE.east(), Direction.WEST, BASE));
        assertTrue(WorkingView.opensIntoBase(BASE.north(), Direction.SOUTH, BASE));
        assertTrue(WorkingView.opensIntoBase(BASE.south(), Direction.NORTH, BASE));
        assertTrue(WorkingView.opensIntoBase(BASE.above(), Direction.DOWN, BASE), "bottom face of the block above");
        assertFalse(WorkingView.opensIntoBase(BASE.below(), Direction.DOWN, BASE));
        assertFalse(WorkingView.opensIntoBase(BASE.below(), Direction.NORTH, BASE));
        assertFalse(WorkingView.opensIntoBase(BASE.west(), Direction.WEST, BASE));
    }

    @Test
    void onlyAViewThatKeepsTheWholeCycleStopsATurn() {
        assertTrue(WorkingView.keepsCycle(WorkingView.Action.CRYSTAL, true, false, false),
                "a ray on the base's top face puts the crystal box under the crosshair too");
        assertFalse(WorkingView.keepsCycle(WorkingView.Action.CRYSTAL, false, false, true),
                "a base side face places a crystal that is not under the crosshair");
        assertTrue(WorkingView.keepsCycle(WorkingView.Action.BREAK, true, true, true),
                "breaking with the base still behind the crystal leaves the base under the crosshair");
        assertFalse(WorkingView.keepsCycle(WorkingView.Action.BREAK, false, true, false),
                "a crystal box overhang leaves no base under the crosshair to place on next");
        assertFalse(WorkingView.keepsCycle(WorkingView.Action.BREAK, false, false, true),
                "a ray on the base alone does not break the crystal");
        assertFalse(WorkingView.keepsCycle(WorkingView.Action.BLOCK, true, true, true),
                "obsidian placement is a single click");
        assertFalse(WorkingView.keepsCycle(WorkingView.Action.NONE, true, true, true));
    }

    @Test
    void aTurnOnlyWaitsOnAViewThatDoesNotKeepTheCycle() {
        assertTrue(WorkingView.waitsForCycle(true, false, false, false), "a moving turn waits on a one-click view");
        assertFalse(WorkingView.waitsForCycle(true, false, false, true), "a target view that keeps the cycle clicks at once");
        assertFalse(WorkingView.waitsForCycle(true, false, true, false), "an arrived turn clicks from any working view");
        assertFalse(WorkingView.waitsForCycle(true, true, false, false), "a look back does not hold the click");
        assertFalse(WorkingView.waitsForCycle(false, false, false, false), "no turn running: any working view clicks");
    }

    @Test
    void anyWorkingViewCountsAsSettled() {
        assertTrue(WorkingView.countsAsSettled(true, false, false), "a working crosshair counts away from the solved view");
        assertTrue(WorkingView.countsAsSettled(true, false, true), "even on an overshoot path if the crosshair works");
        assertTrue(WorkingView.countsAsSettled(false, true, false), "the solved view still counts while the ray is blocked");
        assertFalse(WorkingView.countsAsSettled(false, true, true), "an overshoot off the solved view is not settled");
        assertFalse(WorkingView.countsAsSettled(false, false, false));
    }
}
