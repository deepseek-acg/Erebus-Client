package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure rules for Manual mode's target-less crystal spam: holding right-click with a sword does not need an opponent,
 * so Crystal Aura picks a reachable base or obsidian cell near the player and keeps placing and breaking crystals
 * there. Existing bases and standing crystals come before a new block; within each group the least turn from the
 * player's view wins, then the nearest.
 */
public final class ManualSpam {
    private ManualSpam() {
    }

    /**
     * One target-less candidate before it is checked against the world.
     *
     * @param base       the base block, or the air cell an obsidian block goes in
     * @param kind       what the spot starts from
     * @param clickBlock the block the obsidian click goes on (the support under a fresh cell, otherwise the base)
     * @param clickFace  the face the obsidian click must hit, or null for any
     * @param turn       degrees the camera turns to reach its top center
     * @param distance   blocks from the eye to the crystal's box
     */
    public record Candidate(BlockPos base, Kind kind, BlockPos clickBlock, @Nullable Direction clickFace,
                            double turn, double distance) {
    }

    /**
     * Whether Manual mode should pick its own spot now: right-click is held with a sword and there is no target in
     * range.
     */
    public static boolean noTarget(boolean manualHeld, boolean hasTargets) {
        return manualHeld && !hasTargets;
    }

    /**
     * Whether a target-less spot may start with a new obsidian block: Place obsidian is not Never, Obsidian limit
     * allows another block, and the player carries obsidian.
     */
    public static boolean mayPlaceObsidian(String obsidianMode, boolean underLimit, boolean hasObsidian) {
        return hasObsidian && underLimit && !"Never".equals(obsidianMode);
    }

    /**
     * Whether the self-damage and anti-suicide limits apply to a spot. They protect spots chosen on an opponent. A
     * target-less manual spot is always within block reach of the player, so every crystal there hurts the player and
     * those limits refuse every base next to them, including the obsidian the player just placed; holding right-click
     * on that base is the player's own call, so the limits do not apply to it.
     */
    public static boolean selfChecksApply(boolean hasTarget) {
        return hasTarget;
    }

    /** Existing bases and standing crystals (0) come before a new obsidian cell (1). */
    private static int group(Kind kind) {
        return kind == Kind.OBSIDIAN ? 1 : 0;
    }

    /**
     * The candidates in the order to try them: existing bases and standing crystals first, then new obsidian cells;
     * within each group the least turn from the player's view, then the nearest to the eye, then base position so the
     * order is deterministic.
     */
    public static List<Candidate> rank(List<Candidate> candidates) {
        List<Candidate> out = new ArrayList<>(candidates);
        out.sort(Comparator.comparingInt((Candidate c) -> group(c.kind()))
                .thenComparingDouble(Candidate::turn)
                .thenComparingDouble(Candidate::distance)
                .thenComparingLong(c -> c.base().asLong()));
        return out;
    }
}
