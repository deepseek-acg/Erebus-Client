package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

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
}
