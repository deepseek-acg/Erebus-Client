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
    void aBodyBesideTheBaseIsInsideTheCrystal() {
        AABB onEast = new AABB(1.2, 65, 0.2, 1.8, 66.8, 0.8); // standing on the block east of the base
        AABB diagonal = new AABB(1.2, 65, 1.2, 1.8, 66.8, 1.8); // standing on the block east and south of it
        AABB onBase = new AABB(0.2, 65, 0.2, 0.8, 66.8, 0.8);
        AABB twoAway = new AABB(2.2, 65, 0.2, 2.8, 66.8, 0.8); // standing two blocks east
        AABB above = new AABB(0.2, 67.2, 0.2, 0.8, 69.0, 0.8);
        assertFalse(PlaceRules.crystalBoxClear(BASE, List.of(onEast)), "a player on the next block is inside the crystal");
        assertFalse(PlaceRules.crystalBoxClear(BASE, List.of(diagonal)), "a diagonal neighbour is inside it too");
        assertFalse(PlaceRules.crystalBoxClear(BASE, List.of(onBase)), "standing on the base is inside it");
        assertFalse(PlaceRules.crystalBoxClear(BASE, List.of(twoAway, onEast)), "one body in the box is enough");
        assertTrue(PlaceRules.crystalBoxClear(BASE, List.of(twoAway)), "two blocks away is out of its reach");
        assertTrue(PlaceRules.crystalBoxClear(BASE, List.of(above)), "standing above the crystal's top is clear");
        assertTrue(PlaceRules.crystalBoxClear(BASE, List.of()), "no bodies is clear");
    }

    @Test
    void aStandingBodyBesideTheBaseLeavesTheServersColumnFree() {
        AABB onEast = new AABB(1.2, 65, 0.2, 1.8, 66.8, 0.8);
        AABB overTheEdge = new AABB(0.9, 65, 0.2, 1.5, 66.8, 0.8); // a heel over the base's edge
        assertTrue(PlaceRules.crystalSpaceClear(BASE, List.of(onEast), 0), "the server takes the crystal beside their feet");
        assertFalse(PlaceRules.crystalSpaceClear(BASE, List.of(overTheEdge), 0), "a body over the column refuses it");
        assertFalse(PlaceRules.crystalSpaceClear(BASE, List.of(onEast), PlaceRules.MAX_BODY_MARGIN), "the whole box keeps them out");
        assertFalse(PlaceRules.crystalSpaceClear(BASE, List.of(onEast), PlaceRules.bodyMargin(0.1)), "a slow step is enough to keep it out");
    }

    @Test
    void theMarginGrowsWithSpeedUpToTheWholeBox() {
        assertEquals(0, PlaceRules.bodyMargin(0));
        assertEquals(0, PlaceRules.bodyMargin(Double.NaN));
        assertEquals(0.25, PlaceRules.bodyMargin(0.1), 1e-9);
        assertEquals(PlaceRules.MAX_BODY_MARGIN, PlaceRules.bodyMargin(0.216), 1e-9); // walking
        assertEquals(PlaceRules.MAX_BODY_MARGIN, PlaceRules.bodyMargin(0.28), 1e-9); // sprinting
    }
}
