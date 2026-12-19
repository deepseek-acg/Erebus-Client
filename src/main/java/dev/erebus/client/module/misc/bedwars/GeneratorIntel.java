package dev.erebus.client.module.misc.bedwars;

import net.minecraft.core.BlockPos;

/**
 * One diamond or emerald generator seen in the world: its type, its position from the hologram stand, its tier, and
 * the last countdown and time the hologram was read. The countdown runs on from the last reading while the reading
 * is fresh, so the board can keep ticking between scans.
 */
public final class GeneratorIntel {
    public final String type;
    public final BlockPos pos;
    public int tier;
    public int seconds;
    public long seenAt;

    public GeneratorIntel(String type, BlockPos pos) {
        this.type = type;
        this.pos = pos;
    }

    /** Seconds left from the last reading, or -1 when the hologram gave no countdown. */
    public int remaining(long now) {
        if (seconds < 0) return -1;
        long elapsed = Math.max(0, now - seenAt) / 1000;
        return (int) Math.max(0, seconds - elapsed);
    }

    /** Whether the hologram was read within {@code windowMillis} of {@code now}. */
    public boolean fresh(long now, long windowMillis) {
        return now - seenAt <= windowMillis;
    }
}
