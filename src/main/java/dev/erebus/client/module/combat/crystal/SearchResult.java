package dev.erebus.client.module.combat.crystal;

/**
 * The result of a search.
 *
 * @param best       the best spot with a solved view, or null
 * @param why        the most telling reason when best is null (NONE otherwise)
 * @param exactRated candidates rated with rays
 */
public record SearchResult(@org.jetbrains.annotations.Nullable Spot best, Reject why, int exactRated) {
}
