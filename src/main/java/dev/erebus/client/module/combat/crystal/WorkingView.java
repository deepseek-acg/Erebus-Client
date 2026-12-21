package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * The part of choosing a working view that does not need the running client: which crosshair hit can make a spot
 * cycle's next click, whether a face opens into the base cell, and whether a tick counts as settled. Crystal Aura uses
 * the same rule for its camera checks, its click gate and its settle count, and the pure rules are tested on their own.
 *
 * <p>For placing obsidian ({@link Action#BLOCK}), the solved click face works, any face of a replaceable base cell
 * works, and so does any clickable solid neighbouring face that puts the block into the same base cell. For placing a
 * crystal ({@link Action#CRYSTAL}), any face of a valid base works. For breaking ({@link Action#BREAK}), the armed
 * crystal works anywhere on its box.
 */
public final class WorkingView {
    /** The click the spot's cycle needs next. */
    public enum Action {
        /** No click gate action for this cycle step (a click has already gone out). */
        NONE,
        /** Place obsidian in the base cell. */
        BLOCK,
        /** Place a crystal on the base. */
        CRYSTAL,
        /** Break the armed crystal. */
        BREAK
    }

    private WorkingView() {
    }

    /**
     * Whether a crosshair hit can make {@code action}: the face selected to place obsidian on, any face of a
     * replaceable base cell, or another solid face opening into the base cell; any face of a valid base for a crystal;
     * or the armed crystal for a break.
     */
    public static boolean matches(Action action, boolean baseIsBase, boolean hasArmed, boolean chosenBlockFace,
                                  boolean baseFace, boolean neighbouringFaceIntoBase, boolean crystalHit) {
        return switch (action) {
            case BLOCK -> chosenBlockFace || baseFace || neighbouringFaceIntoBase;
            case CRYSTAL -> baseIsBase && baseFace;
            case BREAK -> hasArmed && crystalHit;
            case NONE -> false;
        };
    }

    /** Whether clicking {@code hitFace} of the block at {@code hitPos} puts a block into {@code base}. */
    public static boolean opensIntoBase(BlockPos hitPos, Direction hitFace, BlockPos base) {
        return hitPos.relative(hitFace).equals(base);
    }

    /**
     * Whether this tick counts as settled: the crosshair can already make the click (any working view on the block or
     * crystal), or the camera still holds the solved view, so a view kept while something blocks the ray does not start
     * over. An overshoot only counts while its path is itself a working view.
     */
    public static boolean countsAsSettled(boolean canAct, boolean atSolvedView, boolean overshooting) {
        return canAct || (atSolvedView && !overshooting);
    }

    /**
     * Whether a working view can also make the spot's follow-up click from the same view, so a crystal spam cycle goes
     * place, break, place without turning between them. Placing a crystal needs the ray on the base's top face: the ray
     * then also enters the crystal box standing on it. Breaking needs the ray on the crystal and, with the crystal out
     * of the way, on the base: the base is then under the crosshair to place the next crystal on. A view that only
     * makes one of the two (a crystal's side overhang, a base's side face) makes the next crystal turn the camera again.
     */
    public static boolean keepsCycle(Action action, boolean baseTopFace, boolean crystalHit, boolean blocksHitBase) {
        return switch (action) {
            case CRYSTAL -> baseTopFace;
            case BREAK -> crystalHit && blocksHitBase;
            case BLOCK, NONE -> false;
        };
    }

    /**
     * Whether a click would wait for a turn that is still moving to reach a view that keeps the spot's click cycle. A
     * turn that has arrived (settled), a look back, or no turn at all clicks from any working view. Kept as a pure
     * rule, but Crystal Aura no longer holds a click for this: any working view clicks at once, and a turn only stops
     * on a cycle-keeping view afterward, so it keeps moving to the solved view while the click's answer is in flight.
     */
    public static boolean waitsForCycle(boolean turning, boolean returning, boolean settled, boolean keepsCycle) {
        return turning && !returning && !settled && !keepsCycle;
    }
}
