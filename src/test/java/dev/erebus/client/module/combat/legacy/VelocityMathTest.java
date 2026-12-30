package dev.erebus.client.module.combat.legacy;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VelocityMathTest {
    private static final Vec3 OWN = new Vec3(0.2, -0.08, 0);
    private static final Vec3 KNOCK = new Vec3(-0.4, 0.36, 0.1);

    private static void same(Vec3 want, Vec3 got) {
        assertEquals(want.x, got.x, 1e-9);
        assertEquals(want.y, got.y, 1e-9);
        assertEquals(want.z, got.z, 1e-9);
    }

    @Test
    void allOfItIsTheServersMotion() {
        same(KNOCK, VelocityMath.taken(OWN, KNOCK, 100, 100));
    }

    /** Nothing taken leaves you moving as you were, instead of stopping you where you stand. */
    @Test
    void noneOfItKeepsYourOwnMotion() {
        same(OWN, VelocityMath.taken(OWN, KNOCK, 0, 0));
    }

    @Test
    void eachDirectionHasItsOwnShare() {
        same(new Vec3(0.2, 0.36, 0), VelocityMath.taken(OWN, KNOCK, 0, 100));
        same(new Vec3(-0.1, -0.08, 0.05), VelocityMath.taken(OWN, KNOCK, 50, 0));
    }

    /** An explosion's push is added to your motion, so its share is a share of the push alone. */
    @Test
    void aPushIsScaled() {
        same(new Vec3(-0.2, 0.09, 0.05), VelocityMath.push(KNOCK, 50, 25));
        same(Vec3.ZERO, VelocityMath.push(KNOCK, 0, 0));
    }

    /** A hit inside the hurt window knocks without damage of its own; a new life restarts the tick count. */
    @Test
    void onlyMotionSoonAfterAHitCounts() {
        assertTrue(VelocityMath.fromHit(100, 100));
        assertTrue(VelocityMath.fromHit(110, 100));
        assertFalse(VelocityMath.fromHit(111, 100));
        assertFalse(VelocityMath.fromHit(5, 100));
        assertFalse(VelocityMath.fromHit(5, -1));
    }

    @Test
    void theJumpKeyIsHeldForAnyLengthInTheRange() {
        assertEquals(1, VelocityMath.holdTicks(1, 3, 0));
        assertEquals(2, VelocityMath.holdTicks(1, 3, 0.5));
        assertEquals(3, VelocityMath.holdTicks(1, 3, 0.999));
        assertEquals(1, VelocityMath.holdTicks(1, 1, 0.999)); // a fixed length stays fixed
        assertEquals(1, VelocityMath.holdTicks(0, 0, 0.5));   // the press itself takes a tick
    }

    @Test
    void theJumpKeyComesUpInTimeForNoSecondJump() {
        assertFalse(VelocityMath.letGo(2, false)); // still in the air with ticks to go
        assertTrue(VelocityMath.letGo(0, false));  // held for as long as it was meant to be
        assertTrue(VelocityMath.letGo(2, true));   // down again already (a low ceiling): held on, it jumps twice
    }
}
