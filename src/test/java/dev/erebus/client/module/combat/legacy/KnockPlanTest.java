package dev.erebus.client.module.combat.legacy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: whether a sprint jump now works against a knockback. */
class KnockPlanTest {
    @Test
    void helpsOnlyFacingIntoIt() {
        assertTrue(KnockPlan.facingInto(0, 1, 0, -0.4));   // looking south, pushed north
        assertFalse(KnockPlan.facingInto(0, 1, 0, 0.4));   // pushed the way you look: a jump adds to it
        assertFalse(KnockPlan.facingInto(0, 1, 0.4, 0));   // from the side
        assertTrue(KnockPlan.facingInto(0.5, 1, 0, -0.4)); // roughly at them
        assertFalse(KnockPlan.facingInto(0, 0, 0, -0.4));  // straight down: no way to push
        assertFalse(KnockPlan.facingInto(0, 1, 0, 0));
    }
}
