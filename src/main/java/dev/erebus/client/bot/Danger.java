package dev.erebus.client.bot;

import dev.erebus.client.module.combat.crystal.Threat;
import dev.erebus.client.module.combat.crystal.Threats;
import org.jetbrains.annotations.Nullable;

/**
 * What one player could do to the other with a blast.
 *
 * @param asIs where they are now
 * @param soon a moment later, in the air: thrown up by a sword hit that could land now, or still flying from one;
 *             {@link Threats#NONE} when neither
 */
public record Danger(Threats asIs, Threats soon) {
    public static final Danger NONE = new Danger(Threats.NONE, Threats.NONE);

    /** The worse of the two, or null when there is nothing. */
    public @Nullable Threat worst() {
        Threat a = asIs.best(), b = soon.best();
        if (a == null || b == null) return a == null ? b : a;
        return b.damage() > a.damage() ? b : a;
    }

    /** How bad it could be at worst, with spots the search had no time to rate. */
    public float atMost() {
        return Math.max(asIs.atMost(), soon.atMost());
    }
}
