package dev.erebus.client.module.combat.crystal;
public record SearchContext(int now, java.util.List<TargetTrack> targets, Rules rules,
                            java.util.function.Predicate<net.minecraft.core.BlockPos> parked,
                            java.util.function.Predicate<net.minecraft.world.entity.boss.enderdragon.EndCrystal> owned,
                            java.util.function.Predicate<TargetTrack> obsidianAllowed,
                            boolean haveCrystals, boolean haveObsidian,
                            @org.jetbrains.annotations.Nullable Spot current, ViewSolver views) {}
