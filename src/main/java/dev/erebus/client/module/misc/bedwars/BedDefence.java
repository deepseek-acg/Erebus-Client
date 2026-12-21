package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;

/**
 * Measures the layers of blocks around a bed: layer k (1..depth) is every block at taxicab distance k from either
 * bed block, from the bed's own height up to k blocks above it. Each layer keeps how many blocks of each id it has
 * and how many of its cells are air (the gaps). {@link #report(Layers)} turns those measurements into the full
 * defence readout with totals, material counts and rows for every layer.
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

    /** One block type in a layer or the whole bed: its registry id, readable name and count. */
    public record BlockCount(String id, String name, int count) {
    }

    /** One measured layer: its 1-based number, block and gap counts, fill ratio and block types. */
    public record LayerRow(int index, int blocks, int gaps, int cells, double fill, List<BlockCount> blocksById) {
    }

    /** Full defence readout: layer and block totals, fill ratio, material totals and every layer. */
    public record Report(int layerCount, int filledLayers, int totalBlocks, int totalGaps, int totalCells,
                         double fill, List<BlockCount> materials, List<LayerRow> layers) {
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

    /** Builds the full defence readout from measured layers; null or empty layers give a zero report. */
    public static Report report(Layers layers) {
        if (layers == null) return new Report(0, 0, 0, 0, 0, 0, List.of(), List.of());
        List<Map<String, Integer>> raw = layers.layers() == null ? List.of() : layers.layers();
        List<Integer> gaps = layers.gaps() == null ? List.of() : layers.gaps();
        Map<String, Integer> totals = new LinkedHashMap<>();
        List<LayerRow> rows = new ArrayList<>(raw.size());
        int filled = 0, totalBlocks = 0, totalGaps = 0;
        for (int i = 0; i < raw.size(); i++) {
            Map<String, Integer> layer = raw.get(i);
            List<BlockCount> blocks = new ArrayList<>();
            int blocksInLayer = 0;
            if (layer != null) {
                for (Map.Entry<String, Integer> e : layer.entrySet()) {
                    String id = e.getKey();
                    int count = e.getValue() == null ? 0 : e.getValue();
                    if (id == null || id.isBlank() || id.equals(AIR) || id.equals("air") || count <= 0) {
                        continue;
                    }
                    blocks.add(new BlockCount(id, GearReader.itemName(id), count));
                    totals.merge(id, count, Integer::sum);
                    blocksInLayer += count;
                }
            }
            blocks.sort(Comparator.<BlockCount>comparingInt(BlockCount::count).reversed()
                    .thenComparing(BlockCount::name));
            int layerGaps = i < gaps.size() && gaps.get(i) != null ? Math.max(0, gaps.get(i)) : 0;
            int cells = blocksInLayer + layerGaps;
            double fill = cells == 0 ? 0 : blocksInLayer / (double) cells;
            if (blocksInLayer > 0) filled++;
            rows.add(new LayerRow(i + 1, blocksInLayer, layerGaps, cells, fill, List.copyOf(blocks)));
            totalBlocks += blocksInLayer;
            totalGaps += layerGaps;
        }
        List<BlockCount> materials = new ArrayList<>(totals.size());
        for (Map.Entry<String, Integer> e : totals.entrySet()) {
            materials.add(new BlockCount(e.getKey(), GearReader.itemName(e.getKey()), e.getValue()));
        }
        materials.sort(Comparator.<BlockCount>comparingInt(BlockCount::count).reversed()
                .thenComparing(BlockCount::name));
        int totalCells = totalBlocks + totalGaps;
        double fill = totalCells == 0 ? 0 : totalBlocks / (double) totalCells;
        return new Report(raw.size(), filled, totalBlocks, totalGaps, totalCells, fill,
                List.copyOf(materials), List.copyOf(rows));
    }

    private static int dist(BlockPos b, int x, int y, int z) {
        return Math.abs(x - b.getX()) + Math.abs(y - b.getY()) + Math.abs(z - b.getZ());
    }
}
