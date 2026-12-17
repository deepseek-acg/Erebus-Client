package dev.erebus.client.module.combat.crystal;

/** Solves the one camera view a spot is worked from (the module implements it with {@code Crosshair.solveSpot}). */
public interface ViewSolver {
    /**
     * A view (whole mouse counts from the current view) satisfying design §3.3 (1)-(3) for this spot, or null. Called at
     * most 3 times per search.
     */
    @org.jetbrains.annotations.Nullable dev.erebus.client.input.Crosshair.Aim solve(net.minecraft.core.BlockPos base,
            net.minecraft.core.BlockPos clickBlock, @org.jetbrains.annotations.Nullable net.minecraft.core.Direction clickFace,
            @org.jetbrains.annotations.Nullable net.minecraft.world.entity.boss.enderdragon.EndCrystal standing);
}
