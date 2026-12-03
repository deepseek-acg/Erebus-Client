package dev.erebus.client.module.combat.crystal;
public final class PlaceRules {
    private PlaceRules() {}
    public enum BlockPlan { NONE, ON_SUPPORT, REPLACE }
    public static boolean isBase(net.minecraft.world.level.block.state.BlockState s) { throw u(); }
    public static net.minecraft.world.phys.AABB crystalColumn(net.minecraft.core.BlockPos base) { throw u(); }
    public static net.minecraft.world.phys.AABB crystalBox(net.minecraft.core.BlockPos base) { throw u(); }
    public static boolean crystalFits(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos base,
                                      java.util.List<net.minecraft.world.entity.Entity> entities,
                                      @org.jetbrains.annotations.Nullable net.minecraft.world.entity.Entity ignore,
                                      java.util.List<net.minecraft.world.phys.AABB> extraBoxes) { throw u(); }
    public static BlockPlan obsidianPlan(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos cell) { throw u(); }
    public static boolean obsidianUnobstructed(net.minecraft.core.BlockPos cell, java.util.List<net.minecraft.world.entity.Entity> entities,
                                               java.util.List<net.minecraft.world.phys.AABB> extraBoxes, double margin) { throw u(); }
    public static boolean clickableSolid(net.minecraft.world.level.block.state.BlockState s) { throw u(); }
    public static FlightModel.Floor floor(net.minecraft.world.level.Level level) { throw u(); }
    public static boolean loadedAndInside(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) { throw u(); }
    private static UnsupportedOperationException u() { return new UnsupportedOperationException("stub"); }
}
