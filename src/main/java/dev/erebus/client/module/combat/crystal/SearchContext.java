package dev.erebus.client.module.combat.crystal;

/**
 * Everything a search needs, built by the module.
 *
 * @param now             the module's tick
 * @param targets         in priority order (the hit opponent first); at most 3 are used
 * @param parked          bases not to offer
 * @param owned           crystals that are ours (for Break = Own)
 * @param obsidianAllowed whether a fresh block may be offered for this target
 * @param current         the spot being worked, or null: it is rated with the keep rule
 * @param views           view solver; null skips solving
 * @param mayBreach       whether a crystal may go on this base just to break the opponent's cover
 */
public record SearchContext(int now, java.util.List<TargetTrack> targets, Rules rules,
                            java.util.function.Predicate<net.minecraft.core.BlockPos> parked,
                            java.util.function.Predicate<net.minecraft.world.entity.boss.enderdragon.EndCrystal> owned,
                            java.util.function.Predicate<TargetTrack> obsidianAllowed,
                            boolean haveCrystals, boolean haveObsidian,
                            @org.jetbrains.annotations.Nullable Spot current, ViewSolver views,
                            java.util.function.Predicate<net.minecraft.core.BlockPos> mayBreach) {
}
