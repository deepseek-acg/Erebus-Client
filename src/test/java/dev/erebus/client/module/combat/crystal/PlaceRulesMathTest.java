package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure (AABB only): the column the server checks and the crystal box (research B1, B4). */
class PlaceRulesMathTest {
    static final BlockPos BASE = new BlockPos(0, 64, 0);

    @Test
    void boxes() {
        assertEquals(new AABB(0, 65, 0, 1, 67, 1), PlaceRules.crystalColumn(BASE));
        assertEquals(new AABB(-0.5, 65, -0.5, 1.5, 67, 1.5), PlaceRules.crystalBox(BASE));
    }

    @Test
    void neighbouringCrystalsBlock() {
        AABB column = PlaceRules.crystalColumn(BASE);
        assertTrue(PlaceRules.crystalBox(BASE.east()).intersects(column));
        assertTrue(PlaceRules.crystalBox(BASE.east().south()).intersects(column));
        assertFalse(PlaceRules.crystalBox(BASE.east(2)).intersects(column));
        assertFalse(PlaceRules.crystalBox(BASE.above(2)).intersects(column));
        assertFalse(PlaceRules.crystalBox(BASE.below(2)).intersects(column));
    }

    @Test
    void theCrystalBoxHoldsTheColumnAndReachesPastTheBase() {
        AABB box = PlaceRules.crystalBox(BASE), column = PlaceRules.crystalColumn(BASE);
        assertTrue(box.minX <= column.minX && box.minY <= column.minY && box.minZ <= column.minZ
                        && box.maxX >= column.maxX && box.maxY >= column.maxY && box.maxZ >= column.maxZ,
                "the crystal's box contains the column the game checks");
    }

    @Test
    void onlyTheColumnRefusesACrystal() {
        // MC EndCrystalItem.java:36-37: the server looks for entities in the block column above the base, not in the
        // crystal's 2×2×2 box. A player standing beside the base is inside the new crystal's box, and still the crystal
        // goes down: that is the spot right next to their feet, the best one there is.
        AABB onEast = new AABB(1.2, 65, 0.2, 1.8, 66.8, 0.8); // standing on the block east of the base
        AABB diagonal = new AABB(1.2, 65, 1.2, 1.8, 66.8, 1.8); // standing on the block east and south of it
        AABB onBase = new AABB(0.2, 65, 0.2, 0.8, 66.8, 0.8);
        AABB overTheEdge = new AABB(0.7, 65, 0.2, 1.3, 66.8, 0.8); // straddling the base's east edge
        AABB above = new AABB(0.2, 67.2, 0.2, 0.8, 69.0, 0.8);
        assertTrue(PlaceRules.crystalBox(BASE).intersects(onEast), "a player on the next block is inside the crystal's box");
        assertTrue(PlaceRules.columnClear(BASE, List.of(), null, null, List.of(onEast)), "but not in the column: the crystal fits");
        assertTrue(PlaceRules.columnClear(BASE, List.of(), null, null, List.of(diagonal)), "a diagonal neighbour doesn't block it either");
        assertFalse(PlaceRules.columnClear(BASE, List.of(), null, null, List.of(onBase)), "standing on the base does");
        assertFalse(PlaceRules.columnClear(BASE, List.of(), null, null, List.of(overTheEdge)), "so does a body reaching over the edge");
        assertFalse(PlaceRules.columnClear(BASE, List.of(), null, null, List.of(onEast, onBase)), "one body in the column is enough");
        assertTrue(PlaceRules.columnClear(BASE, List.of(), null, null, List.of(above)), "standing above the column's top is clear");
    }
}
