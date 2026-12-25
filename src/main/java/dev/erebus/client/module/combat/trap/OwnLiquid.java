package dev.erebus.client.module.combat.trap;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;

/**
 * The lava and water sources your own modules put down (Auto Lava, Anti Fire), so Auto Drain leaves them to the module
 * that placed them, also with Ignore your own off.
 */
public final class OwnLiquid {
    /** How long a placed source stays marked, in milliseconds: they are picked up or left well before. */
    private static final long KEEP_MS = 30_000;
    private static final Map<Long, Long> placed = new HashMap<>();

    private OwnLiquid() {
    }

    public static void mark(BlockPos pos) {
        placed.put(pos.asLong(), System.currentTimeMillis() + KEEP_MS);
    }

    public static void unmark(BlockPos pos) {
        placed.remove(pos.asLong());
    }

    public static boolean has(BlockPos pos) {
        Long until = placed.get(pos.asLong());
        if (until == null) return false;
        if (until < System.currentTimeMillis()) {
            placed.remove(pos.asLong());
            return false;
        }
        return true;
    }
}
