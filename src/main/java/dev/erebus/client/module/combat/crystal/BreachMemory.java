package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * Keeps crystals spent on an opponent's cover from being thrown away where it doesn't come down: they put the blocks
 * back, or the server doesn't let explosions break blocks. One goes on a base, and a second if the first wasn't enough;
 * when that keeps happening, none do for a while.
 */
public final class BreachMemory {
    /** Most crystals for the cover seen from one base, within {@link #MEMORY} ticks. */
    static final int PER_BASE = 2, MEMORY = 200;
    /** This many bases that needed a second one stop them all for {@link #PAUSE} ticks. */
    static final int MAX_FAILS = 3, PAUSE = 1200;

    private record Tries(int count, int last) {
    }

    private final Map<BlockPos, Tries> tries = new HashMap<>();
    private int fails, pausedUntil = Integer.MIN_VALUE;

    /** A crystal for the cover seen from {@code base} is being broken. */
    public void note(BlockPos base, int now) {
        tries.values().removeIf(t -> now - t.last > MEMORY);
        Tries t = tries.get(base);
        tries.put(base.immutable(), new Tries(t == null ? 1 : t.count + 1, now));
        if (t != null && ++fails >= MAX_FAILS) {
            fails = 0;
            pausedUntil = now + PAUSE;
        }
    }

    /** Whether another may go on {@code base}. */
    public boolean allows(BlockPos base, int now) {
        if (now < pausedUntil) return false;
        Tries t = tries.get(base);
        return t == null || now - t.last > MEMORY || t.count < PER_BASE;
    }

    /** A crystal on {@code base} reaches them now: if one went there for their cover before, it does come down here. */
    public void worked(BlockPos base) {
        if (tries.containsKey(base)) fails = 0;
    }

    public void clear() {
        tries.clear();
        fails = 0;
        pausedUntil = Integer.MIN_VALUE;
    }
}
