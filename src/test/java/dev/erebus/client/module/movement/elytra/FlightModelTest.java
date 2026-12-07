package dev.erebus.client.module.movement.elytra;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the angles an elytra is steered by, in Minecraft's axes (yaw 0 = +Z, 90 = -X; pitch down is positive). */
class FlightModelTest {
    @Test
    void yawFacesTheRightWay() {
        assertEquals(0, FlightModel.yawTo(0, 1), 1e-4, "yaw 0 looks at +Z");
        assertEquals(90, FlightModel.yawTo(-1, 0), 1e-4, "yaw 90 looks at -X");
        assertEquals(-90, FlightModel.yawTo(1, 0), 1e-4, "yaw -90 looks at +X");
        assertEquals(180, Math.abs(FlightModel.yawTo(0, -1)), 1e-4, "looking at -Z is half a turn either way");
        assertEquals(45, FlightModel.yawTo(-1, 1), 1e-4);
        assertEquals(-45, FlightModel.yawTo(1, 1), 1e-4);
        assertEquals(135, FlightModel.yawTo(-1, -1), 1e-4);
        assertEquals(-135, FlightModel.yawTo(1, -1), 1e-4);
        // only the direction matters, not how far away the point is
        assertEquals(FlightModel.yawTo(-3, 7), FlightModel.yawTo(-30, 70), 1e-4);
    }

    @Test
    void pitchPointsAtTheTarget() {
        assertEquals(0, FlightModel.pitchFor(0, 10), 1e-9, "level target, level nose");
        assertEquals(-45, FlightModel.pitchFor(10, 10), 1e-6, "a target as high as it is far: 45 degrees up");
        assertEquals(45, FlightModel.pitchFor(-10, 10), 1e-6, "below: 45 degrees down");
        assertEquals(-30, FlightModel.pitchFor(10, 10 * Math.sqrt(3)), 1e-6);
        assertEquals(-90, FlightModel.pitchFor(10, 0), 0.01, "straight up");
        assertEquals(90, FlightModel.pitchFor(-10, 0), 0.01, "straight down");
        assertEquals(-45, FlightModel.pitchFor(20, 20), 1e-6, "same climb angle, twice the distance");
    }

    @Test
    void stallNeedsSlowNoseUpAndNoClimb() {
        assertTrue(FlightModel.stalling(5, -30, -0.1));
        assertTrue(FlightModel.stalling(8.99, -19, 0.02));
        assertFalse(FlightModel.stalling(9, -30, 0), "9 m/s is fast enough");
        assertFalse(FlightModel.stalling(20, -30, 0), "fast");
        assertFalse(FlightModel.stalling(5, -18, 0), "not nose-up enough");
        assertFalse(FlightModel.stalling(5, -30, 0.03), "still gaining height");
        assertFalse(FlightModel.stalling(5, 30, 0), "diving never stalls");
    }

    @Test
    void wrapStaysInRangeAndRepeats() {
        assertEquals(0, FlightModel.wrap(0), 1e-9);
        assertEquals(0, FlightModel.wrap(360), 1e-9);
        assertEquals(0, FlightModel.wrap(-360), 1e-9);
        assertEquals(0, FlightModel.wrap(720), 1e-9);
        assertEquals(90, FlightModel.wrap(90), 1e-9);
        assertEquals(90, FlightModel.wrap(450), 1e-9);
        assertEquals(90, FlightModel.wrap(-270), 1e-9);
        assertEquals(-179, FlightModel.wrap(181), 1e-9);
        assertEquals(179, FlightModel.wrap(-181), 1e-9);
        // half a turn either way is the same direction
        assertEquals(FlightModel.wrap(180), FlightModel.wrap(-180), 1e-9);
        assertEquals(FlightModel.wrap(540), FlightModel.wrap(-180), 1e-9);
        for (double a = -2000; a <= 2000; a += 3.7) {
            double w = FlightModel.wrap(a);
            assertTrue(w >= -180 && w < 180, "in range: " + a + " -> " + w);
            assertEquals(w, FlightModel.wrap(a + 720), 1e-9, "one period later: " + a);
        }
    }
}
