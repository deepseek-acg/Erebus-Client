package dev.erebus.client.module.combat.crystal;

import org.jetbrains.annotations.Nullable;

/**
 * What one player could do to another with a blast, as of now.
 *
 * @param best   the most damage of all, however many clicks it takes; null when nothing was found
 * @param now    the most damage with a single click, or how bad that could still be when the search had to stop early;
 *               null when nothing stands ready
 * @param atMost how bad it could be at worst: {@code best}'s damage, or more when the search had to stop early and left
 *               spots unrated
 */
public record Threats(@Nullable Threat best, @Nullable Threat now, float atMost) {
    public static final Threats NONE = new Threats(null, null, 0);
}
