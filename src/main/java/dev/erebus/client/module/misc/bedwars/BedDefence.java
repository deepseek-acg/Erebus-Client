package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;

/**
 * Measures the layers of blocks around a bed: layer k (1..depth) is every block at taxicab distance k from either
 * bed block, from the bed's own height up to k blocks above it. Each layer keeps how many blocks of each id it has
 * and how many of its cells are air (the gaps).
 */
public final class BedDefence {
    /** The air id, and the only id not counted as a block. */
    public static final String AIR = "minecraft:air";
    /** The default depth: four layers out from the bed. */
    public static final int DEFAULT_DEPTH = 4;

    private BedDefence() {
    }

    /** Block ids as the world gives them. */
    public interface Blocks {
        String id(int x, int y, int z);
    }

    /** One count map per layer (index 0 is layer 1), and the air count per layer in the same order. */
    public record Layers(List<Map<String, Integer>> layers, List<Integer> gaps) {
    }

    /**
     * Counts the layers around the bed whose two blocks are {@code foot} and {@code head}. Cells on the bed itself are
     * skipped; a cell whose id is null or blank is air.
     */
    public static Layers measure(BlockPos foot, BlockPos head, Blocks blocks, int depth) {
        int d = Math.max(1, depth);
        int baseY = foot.getY();
        List<Map<String, Integer>> layers = new ArrayList<>(d);
        List<Integer> gaps = new ArrayList<>(d);
        for (int k = 1; k <= d; k++) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            int air = 0;
            for (int x = Math.min(foot.getX(), head.getX()) - k; x <= Math.max(foot.getX(), head.getX()) + k; x++) {
                for (int z = Math.min(foot.getZ(), head.getZ()) - k; z <= Math.max(foot.getZ(), head.getZ()) + k; z++) {
                    for (int y = baseY; y <= baseY + k; y++) {
                        int dist = Math.min(dist(foot, x, y, z), dist(head, x, y, z));
                        if (dist != k) continue;
                        String id = blocks.id(x, y, z);
                        if (id == null || id.isBlank() || id.equals(AIR) || id.equals("air")) {
                            air++;
                        } else {
                            counts.merge(id, 1, Integer::sum);
                        }
                    }
                }
            }
            layers.add(counts);
            gaps.add(air);
        }
        return new Layers(List.copyOf(layers), List.copyOf(gaps));
    }

    private static int dist(BlockPos b, int x, int y, int z) {
        return Math.abs(x - b.getX()) + Math.abs(y - b.getY()) + Math.abs(z - b.getZ());
    }
}
