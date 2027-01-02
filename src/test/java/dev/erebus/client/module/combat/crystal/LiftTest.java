package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Pure: where a hit leaves somebody a moment later. */
class LiftTest {
    private static final Vec3 VICTIM = Vec3.ZERO;
    private static final FlightModel.Floor FLAT = (x, y, z) -> 0;

    private static Vec3 lift(double distance, double resistance) {
        return lift(distance, resistance, p -> true);
    }

    private static Vec3 lift(double distance, double resistance, Predicate<Vec3> seen) {
        Vec3 eye = new Vec3(distance, 1.62, 0);
        return Lift.soon(eye, new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3), VICTIM, Vec3.ZERO, true, resistance, FLAT, seen);
    }

    @Test
    void aSprintHitThrowsAStandingPlayerOneBlockUp() {
        Vec3 at = lift(2.5, 0.4); // four pieces of netherite
        assertEquals(1.088, at.y, 0.001);
        assertEquals(-1.048, at.x, 0.001);
        assertEquals(0, at.z, 0.001);
    }

    @Test
    void somebodyAlreadyThrownFliesOn() {
        Vec3 feet = new Vec3(0, 0.4, 0); // one tick after the hit
        Vec3 at = Lift.soon(new Vec3(9, 1.62, 0), new AABB(-0.3, 0.4, -0.3, 0.3, 2.2, 0.3), feet,
                new Vec3(0, 0.3136, 0), false, 0.4, FLAT, p -> false); // no second hit needed
        assertEquals(1.153, at.y, 0.001);
    }

    @Test
    void nobodyHitsFromOutOfReach() {
        assertNull(lift(3.9, 0.4));
    }

    @Test
    void nobodyHitsThroughAWall() {
        assertNull(lift(2.5, 0.4, p -> false));
    }

    @Test
    void aHeadOverTheWallIsEnough() {
        assertEquals(1.088, lift(2.5, 0.4, p -> p.y > 1.5).y, 0.001);
    }

    @Test
    void fullResistanceStaysPut() {
        assertNull(lift(2.5, 1));
    }
}
