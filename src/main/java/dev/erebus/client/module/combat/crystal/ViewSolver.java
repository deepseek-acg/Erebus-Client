package dev.erebus.client.module.combat.crystal;
public interface ViewSolver {
    @org.jetbrains.annotations.Nullable dev.erebus.client.input.Crosshair.Aim solve(net.minecraft.core.BlockPos base,
            net.minecraft.core.BlockPos clickBlock, @org.jetbrains.annotations.Nullable net.minecraft.core.Direction clickFace,
            @org.jetbrains.annotations.Nullable net.minecraft.world.entity.boss.enderdragon.EndCrystal standing);
}
