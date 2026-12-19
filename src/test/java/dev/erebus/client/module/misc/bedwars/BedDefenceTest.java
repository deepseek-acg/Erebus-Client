package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedDefence.Layers;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class BedDefenceTest {
    private static final BlockPos FOOT = new BlockPos(0, 64, 0);
    private static final BlockPos HEAD = new BlockPos(1, 64, 0);

    /** A world of block ids; anything not set is air. */
    private static final class Grid implements BedDefence.Blocks {
        final Map<String, String> ids = new HashMap<>();

        Grid put(int x, int y, int z, String id) {
            ids.put(x + "," + y + "," + z, id);
            return this;
        }

        @Override
        public String id(int x, int y, int z) {
            return ids.getOrDefault(x + "," + y + "," + z, BedDefence.AIR);
        }
    }

    /** Counts the cells of layer k for this bed, the same definition the test expects the measure to follow. */
    private static int cellsOfLayer(int k) {
        int n = 0;
        for (int x = -k; x <= 1 + k; x++) {
            for (int z = -k; z <= k; z++) {
                for (int y = 0; y <= k; y++) {
                    int d = Math.min(dist(0, y, z, x), dist(1, y, z, x));
                    if (d == k) n++;
                }
            }
        }
        return n;
    }

    private static int dist(int bx, int by, int bz, int x) {
        return Math.abs(x - bx) + Math.abs(by) + Math.abs(bz);
    }

    @Test
    void bareBedHasAllGaps() {
        Layers l = BedDefence.measure(FOOT, HEAD, new Grid(), 2);
        assertEquals(2, l.layers().size());
        assertTrue(l.layers().get(0).isEmpty());
        assertTrue(l.layers().get(1).isEmpty());
        assertEquals(cellsOfLayer(1), l.gaps().get(0));
        assertEquals(cellsOfLayer(2), l.gaps().get(1));
        assertEquals(8, l.gaps().get(0));
    }

    @Test
    void woolShellLayerOne() {
        Grid g = new Grid();
        // the six sides and the two blocks above the bed: every cell of layer 1
        int[][] cells = {{-1, 0, 0}, {2, 0, 0}, {0, 0, 1}, {0, 0, -1}, {1, 0, 1}, {1, 0, -1}, {0, 1, 0}, {1, 1, 0}};
        for (int[] c : cells) g.put(c[0], 64 + c[1], c[2], "minecraft:white_wool");
        Layers l = BedDefence.measure(FOOT, HEAD, g, 1);
        assertEquals(Map.of("minecraft:white_wool", 8), l.layers().get(0));
        assertEquals(0, l.gaps().get(0));
    }

    @Test
    void twoLayersEndStoneThenWool() {
        Grid g = new Grid();
        int wool = 0;
        for (int x = -2; x <= 3; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 64; y <= 66; y++) {
                    int d = Math.min(Math.abs(x) + Math.abs(y - 64) + Math.abs(z),
                            Math.abs(x - 1) + Math.abs(y - 64) + Math.abs(z));
                    if (d == 1) g.put(x, y, z, "minecraft:end_stone");
                    if (d == 2) {
                        g.put(x, y, z, "minecraft:white_wool");
                        wool++;
                    }
                }
            }
        }
        Layers l = BedDefence.measure(FOOT, HEAD, g, 2);
        assertEquals(Map.of("minecraft:end_stone", 8), l.layers().get(0));
        assertEquals(0, l.gaps().get(0));
        assertEquals(Map.of("minecraft:white_wool", wool), l.layers().get(1));
        assertEquals(0, l.gaps().get(1));
        assertEquals(cellsOfLayer(2), wool);
    }

    @Test
    void gapCounted() {
        Grid g = new Grid();
        int[][] cells = {{-1, 0, 0}, {2, 0, 0}, {0, 0, 1}, {0, 0, -1}, {1, 0, 1}, {1, 0, -1}, {1, 1, 0}};
        for (int[] c : cells) g.put(c[0], 64 + c[1], c[2], "minecraft:white_wool");
        Layers l = BedDefence.measure(FOOT, HEAD, g, 1);
        // one cell of layer 1 left open (above the foot block): a gap
        assertEquals(1, l.gaps().get(0));
        assertEquals(7, l.layers().get(0).get("minecraft:white_wool"));
    }
}
