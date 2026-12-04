package dev.erebus.client.module.combat.guard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the shield's blocking arc as LivingEntity.applyItemBlocking measures it (1.21.11). */
class GuardMathTest {
    @Test
    void yawFollowsMinecraftConvention() {
        assertEquals(0, GuardMath.yawTo(0, 1), 1e-4);    // +z (south)
        assertEquals(90, GuardMath.yawTo(-1, 0), 1e-4);  // −x (west)
        assertEquals(-90, GuardMath.yawTo(1, 0), 1e-4);  // +x (east)
        assertEquals(180, Math.abs(GuardMath.yawTo(0, -1)), 1e-4); // −z (north)
    }

    @Test
    void shieldCoversNinetyDegreesEitherSide() {
        assertTrue(GuardMath.covers(0, 0, 1, 0));      // straight ahead
        assertTrue(GuardMath.covers(0, 1, 0.01, 0));   // just inside 90° to the side
        assertFalse(GuardMath.covers(0, 1, -0.01, 0)); // just behind the side
        assertFalse(GuardMath.covers(0, 0, -1, 0));    // behind
        assertFalse(GuardMath.covers(0, 1, 0.01, 15)); // the margin keeps it well inside
        assertTrue(GuardMath.covers(123, 0, 0, 30));   // right above or below the feet: blocked whatever the yaw
    }

    @Test
    void angleMatchesTheViewVector() {
        assertEquals(0, GuardMath.angleOff(90, -2, 0), 1e-6);
        assertEquals(180, GuardMath.angleOff(90, 2, 0), 1e-6);
        assertEquals(45, GuardMath.angleOff(0, 1, 1), 1e-4);
    }

    @Test
    void bestYawCoversTheMostDamage() {
        // a big blast behind (north) and a small one ahead (south): turn to the big one
        double[] dirs = {0, -2, 0, 2};
        double[] w = {20, 5};
        float yaw = GuardMath.bestYaw(dirs, w, 0, 15);
        assertTrue(GuardMath.covers(yaw, 0, -2, 15));
    }

    @Test
    void bestYawKeepsTheCurrentViewWhenItAlreadyCovers() {
        double[] dirs = {0.5, 2};
        double[] w = {10};
        assertEquals(10, GuardMath.bestYaw(dirs, w, 10, 15), 1e-4);
    }

    @Test
    void bestYawCoversTwoBlastsNinetyApartAtOnce() {
        // east and south: a yaw between them covers both, with the margin
        double[] dirs = {2, 0, 0, 2};
        double[] w = {10, 10};
        float yaw = GuardMath.bestYaw(dirs, w, 180, 15);
        assertTrue(GuardMath.covers(yaw, 2, 0, 15));
        assertTrue(GuardMath.covers(yaw, 0, 2, 15));
    }

    @Test
    void wrapStaysInRange() {
        assertEquals(-170, GuardMath.wrap(190), 1e-9);
        assertEquals(170, GuardMath.wrap(-190), 1e-9);
        assertEquals(0, GuardMath.wrap(720), 1e-9);
    }
}
