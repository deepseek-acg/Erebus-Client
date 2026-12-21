package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when Manual mode spams without a target, what it may place, and which target-less spot it tries first. */
class ManualSpamTest {

    @Test
    void spamStartsOnlyWhenManualIsHeldAndNoTargetIsInRange() {
        assertTrue(ManualSpam.noTarget(true, false));
        assertFalse(ManualSpam.noTarget(false, false), "manual off");
        assertFalse(ManualSpam.noTarget(true, true), "a target in range uses the normal target rules");
        assertFalse(ManualSpam.noTarget(false, true));
    }

    @Test
    void newObsidianNeedsItAllowedWithinTheLimitAndInTheHotbar() {
        assertTrue(ManualSpam.mayPlaceObsidian("After a hit", true, true));
        assertTrue(ManualSpam.mayPlaceObsidian("When needed", true, true));
        assertFalse(ManualSpam.mayPlaceObsidian("Never", true, true), "Place obsidian Never");
        assertFalse(ManualSpam.mayPlaceObsidian("After a hit", false, true), "Obsidian limit reached");
        assertFalse(ManualSpam.mayPlaceObsidian("When needed", true, false), "no obsidian in the hotbar");
    }

    @Test
    void targetlessSpotsSkipTheSelfDamageAndAntiSuicideLimits() {
        assertFalse(ManualSpam.selfChecksApply(false), "a base next to the player would always fail Max self damage");
        assertTrue(ManualSpam.selfChecksApply(true), "spots chosen on an opponent keep the limits");
    }

    @Test
    void existingBasesAndCrystalsComeBeforeANewBlock() {
        BlockPos a = new BlockPos(0, 64, 0), b = new BlockPos(1, 64, 0), c = new BlockPos(2, 64, 0);
        ManualSpam.Candidate cell = new ManualSpam.Candidate(a, Kind.OBSIDIAN, a.below(), Direction.UP, 0.0, 1.0);
        ManualSpam.Candidate base = new ManualSpam.Candidate(b, Kind.BASE, b, null, 45.0, 4.0);
        ManualSpam.Candidate crystal = new ManualSpam.Candidate(c, Kind.STANDING, c, null, 60.0, 5.0);
        List<ManualSpam.Candidate> ranked = ManualSpam.rank(List.of(cell, crystal, base));
        assertEquals(Kind.BASE, ranked.get(0).kind(), "existing base before the new cell even with more turn");
        assertEquals(Kind.STANDING, ranked.get(1).kind());
        assertEquals(Kind.OBSIDIAN, ranked.get(2).kind(), "a new block is the last resort");
    }

    @Test
    void withinAGroupTheLeastTurnWinsThenTheNearest() {
        BlockPos a = new BlockPos(0, 64, 0), b = new BlockPos(1, 64, 0), c = new BlockPos(2, 64, 0), d = new BlockPos(3, 64, 0);
        ManualSpam.Candidate farTurn = new ManualSpam.Candidate(a, Kind.BASE, a, null, 40.0, 1.0);
        ManualSpam.Candidate nearTurnFar = new ManualSpam.Candidate(b, Kind.BASE, b, null, 10.0, 4.0);
        ManualSpam.Candidate nearTurnNear = new ManualSpam.Candidate(c, Kind.OBSIDIAN, c.below(), Direction.UP, 10.0, 2.0);
        ManualSpam.Candidate nearTurnNearSame = new ManualSpam.Candidate(d, Kind.OBSIDIAN, d.below(), Direction.UP, 10.0, 2.0);
        List<ManualSpam.Candidate> bothBases = ManualSpam.rank(List.of(farTurn, nearTurnFar));
        assertEquals(b, bothBases.get(0).base(), "least turn first");
        List<ManualSpam.Candidate> cells = ManualSpam.rank(List.of(nearTurnNearSame, nearTurnNear));
        assertEquals(c, cells.get(0).base(), "equal turn and distance tie breaks on position");
        List<ManualSpam.Candidate> mixed = ManualSpam.rank(List.of(nearTurnFar, nearTurnNear));
        assertEquals(b, mixed.get(0).base(), "an existing base still beats a new cell with the same turn");
        assertEquals(c, mixed.get(1).base());
    }
}
