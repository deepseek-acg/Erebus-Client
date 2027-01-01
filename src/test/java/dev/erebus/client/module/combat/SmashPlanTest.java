package dev.erebus.client.module.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SmashPlanTest {
    /** Full netherite with Protection IV. */
    private static final float ARMOR = 20, TOUGHNESS = 12;
    private static final int PROTECTION = 16;

    @Test
    void damageAfterNetheriteIsTheGames() {
        // 62 raw: 20 - 62 / 5 = 7.6 armor points left, then Protection's 64%
        assertEquals(62 * (1 - 7.6 / 25) * 0.36, SmashPlan.dealt(62, ARMOR, TOUGHNESS, PROTECTION, 0), 1e-3);
        // Breach IV takes 60 points off the share the armor stops, which leaves nothing of it here
        assertEquals(62 * 0.36, SmashPlan.dealt(62, ARMOR, TOUGHNESS, PROTECTION, 4), 1e-3);
    }

    @Test
    void sprintStaysWhenCrystalsFollowAndTheSmashPopsWithoutACrit() {
        assertTrue(SmashPlan.keepsSprint(true, 62, 93, ARMOR, TOUGHNESS, PROTECTION, 0, 15));
    }

    @Test
    void sprintGoesWhenOnlyACritPops() {
        // about 15.5 without a crit, 28.1 with one
        assertFalse(SmashPlan.keepsSprint(true, 62, 93, ARMOR, TOUGHNESS, PROTECTION, 0, 20));
    }

    @Test
    void sprintStaysWhenNeitherPops() {
        assertTrue(SmashPlan.keepsSprint(true, 20, 30, ARMOR, TOUGHNESS, PROTECTION, 0, 20));
    }

    @Test
    void sprintGoesWithNothingToFollow() {
        assertFalse(SmashPlan.keepsSprint(false, 62, 93, ARMOR, TOUGHNESS, PROTECTION, 0, 5));
    }

    @Test
    void chestplateStaysOnForCpvpUnlessWindBurst() {
        assertTrue(SmashPlan.keepsChestplate(true, true, 0));
        assertFalse(SmashPlan.keepsChestplate(true, true, 1)); // the burst needs the wings
        assertFalse(SmashPlan.keepsChestplate(false, true, 0));
        assertFalse(SmashPlan.keepsChestplate(true, false, 0)); // something else was worn to get the wings off
    }
}
