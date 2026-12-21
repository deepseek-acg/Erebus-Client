package dev.erebus.client.module.combat.crystal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Pure: remembers opponents whose Thorns has damaged us, for a limited time. Keyed by UUID, never entity id, so a new
 * entity that reuses an id cannot inherit the allowance. Crystal Aura uses it as a fallback when the server hides the
 * enchantments on armour.
 */
public final class ThornsMemory {
    /** How long a Thorns hit marks its wearer, in ticks (10 s: enough to cover the next hit and its crystals). */
    public static final int MEMORY_TICKS = 200;

    private final Map<UUID, Integer> until = new HashMap<>();

    /** Record that {@code wearer}'s Thorns damaged us at client tick {@code tick}. */
    public void note(UUID wearer, int tick) {
        if (wearer != null) until.put(wearer, tick + MEMORY_TICKS);
    }

    /** Whether {@code wearer} is still remembered at {@code tick}. */
    public boolean active(UUID wearer, int tick) {
        Integer expiry = wearer == null ? null : until.get(wearer);
        return expiry != null && tick <= expiry;
    }

    /** Drops every memory that has expired by {@code tick}. */
    public void expire(int tick) {
        until.values().removeIf(expiry -> expiry < tick);
    }

    public void clear() {
        until.clear();
    }
}
