package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure (AABB only): the per-column entity index gives every placement check exactly the answer the full list gives,
 * with many boxes (a pile of drops after a kill, players, crystals) in and around the grid.
 */
class ColumnIndexTest {
    static final int X0 = -3, Z0 = 7, N = 7, Y0 = 60, Y1 = 63;

    @Test
    void sameAnswersAsTheFullList() {
        Random r = new Random(1234);
        List<AABB> boxes = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            double w = switch (i % 4) {
                case 0 -> 0.25;  // item
                case 1 -> 0.6;   // player
                case 2 -> 2.0;   // crystal
                default -> 0.5;  // XP orb, arrow
            };
            double h = w == 0.6 ? 1.8 : w;
            double x = X0 - 3 + r.nextDouble() * (N + 6), y = Y0 - 3 + r.nextDouble() * 12, z = Z0 - 3 + r.nextDouble() * (N + 6);
            // some exactly on block edges, where strict intersection matters
            if (i % 7 == 0) x = Math.floor(x) - w / 2 + (i % 2 == 0 ? 0 : 0.5);
            boxes.add(new AABB(x - w / 2, y, z - w / 2, x + w / 2, y + h, z + w / 2));
        }
        ColumnIndex<AABB> index = new ColumnIndex<>(X0, Z0, N, Y0, Y1, boxes, b -> b, b -> true);
        int checked = 0, blocked = 0;
        for (int x = X0; x < X0 + N; x++) {
            for (int z = Z0; z < Z0 + N; z++) {
                for (int y = Y0; y <= Y1; y++) {
                    BlockPos base = new BlockPos(x, y, z);
                    List<AABB> bucket = index.at(x, y, z);
                    assertNotNull(bucket);
                    AABB column = PlaceRules.crystalColumn(base);
                    AABB cell = new AABB(base);
                    for (double margin : new double[]{0, 0.25}) {
                        boolean fullColumn = boxes.stream().anyMatch(b -> b.intersects(column));
                        boolean idxColumn = bucket.stream().anyMatch(b -> b.intersects(column));
                        assertEquals(fullColumn, idxColumn, "column " + base);
                        boolean fullCell = boxes.stream().anyMatch(b -> b.inflate(margin).intersects(cell));
                        boolean idxCell = bucket.stream().anyMatch(b -> b.inflate(margin).intersects(cell));
                        assertEquals(fullCell, idxCell, "cell " + base + " margin " + margin);
                        checked++;
                        if (fullColumn) blocked++;
                    }
                }
            }
        }
        assertTrue(checked > 0 && blocked > 0 && blocked < checked);
    }

    @Test
    void outsideTheGridFallsBack() {
        ColumnIndex<AABB> index = new ColumnIndex<>(X0, Z0, N, Y0, Y1, List.of(), b -> b, b -> true);
        assertNull(index.at(X0 - 1, Y0, Z0));
        assertNull(index.at(X0, Y0, Z0 + N));
        assertNull(index.at(X0, Y1 + 1, Z0));
        assertNull(index.at(X0, Y0 - 1, Z0));
        assertEquals(List.of(), index.at(X0, Y0, Z0));
    }

    @Test
    void dropsWhatCantMatter() {
        AABB far = new AABB(100, 60, 100, 101, 61, 101);
        AABB near = new AABB(X0 + 0.2, Y0 + 1, Z0 + 0.2, X0 + 0.45, Y0 + 1.25, Z0 + 0.45);
        ColumnIndex<AABB> index = new ColumnIndex<>(X0, Z0, N, Y0, Y1, List.of(far, near), b -> b, b -> b != near);
        for (int x = X0; x < X0 + N; x++) for (int z = Z0; z < Z0 + N; z++) assertTrue(index.at(x, Y0, z).isEmpty());
    }
}
