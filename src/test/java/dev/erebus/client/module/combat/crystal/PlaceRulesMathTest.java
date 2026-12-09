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
                "the box a body must stay out of contains the column the game checks");
    }

    @Test
    void onlyABodyInTheColumnBlocksThePlacement() {
        AABB onEast = new AABB(1.2, 65, 0.2, 1.8, 66.8, 0.8); // standing on the block east of the base
        AABB onBase = new AABB(0.2, 65, 0.2, 0.8, 66.8, 0.8);
        AABB besideButTall = new AABB(1.2, 67.2, 0.2, 1.8, 69.0, 0.8); // above the crystal's top
        assertFalse(PlaceRules.crystalColumn(BASE).intersects(onEast), "a player beside the base is outside the column the game checks");
        assertFalse(PlaceRules.crystalColumn(BASE).intersects(besideButTall), "nor one standing above its top");
        assertTrue(PlaceRules.crystalColumn(BASE).intersects(onBase), "a body on the base fills the column");
    }

    @Test
    void theColumnCheckJudgesTheTargetsPredictedBoxes() {
        AABB beside = new AABB(1.2, 65, 0.2, 1.8, 66.8, 0.8); // standing on the block east of the base
        AABB onBase = new AABB(0.2, 65, 0.2, 0.8, 66.8, 0.8);
        assertTrue(PlaceRules.columnClear(BASE, List.of(), null, null, List.of(beside)),
                "a predicted body beside the base doesn't fill its column; the crystal may reach into its hitbox");
        assertFalse(PlaceRules.columnClear(BASE, List.of(), null, null, List.of(onBase)),
                "a predicted body on the base fills the column, and the server would refuse the crystal");
    }
}
