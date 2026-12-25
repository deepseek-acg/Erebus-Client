package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: whole mouse counts, the fraction kept for the next frame, and the last count forced onto the target. */
class MouseCountsTest {
    private static final double PER_COUNT = 0.15; // degrees per count at the default sensitivity

    @Test
    void aCountAndItsFractionAreSplitBetweenFrames() {
        MouseCounts.Step step = MouseCounts.step(1.6, 0, 5, 0, PER_COUNT, 0f);
        assertEquals(2, step.x());
        assertEquals(-0.4, step.carryX(), 1e-9);
    }

    @Test
    void theCarryIsAddedToTheNextFrameUntilItMakesACount() {
        MouseCounts.Step first = MouseCounts.step(0.5, 0, 5, 0, PER_COUNT, 0f);
        assertEquals(0, first.x(), "half a count is not a count yet");
        assertEquals(0.5, first.carryX(), 1e-9);
        MouseCounts.Step second = MouseCounts.step(0.5 + first.carryX(), 0, 4.9, 0, PER_COUNT, 0f);
        assertEquals(1, second.x(), "the two halves make one count");
        assertEquals(0, second.carryX(), 1e-9);
    }

    @Test
    void theLastFractionOfACountIsForcedOntoTheTarget() {
        MouseCounts.Step step = MouseCounts.step(0.2, 0, 0.2, 0, PER_COUNT, 0f);
        assertEquals(1, step.x());
        assertEquals(0, step.carryX(), 1e-9);
    }

    @Test
    void anAxisAlreadyOnTargetDoesNotBankItsSidewaysBow() {
        // a pure pitch turn with the curve bowing the path sideways: the yaw error is zero, so no yaw count may be
        // saved up for later (it used to fire as a jump once the camera next had to turn)
        MouseCounts.Step step = MouseCounts.step(40, -8, 0, 14, PER_COUNT, 0f);
        assertEquals(0, step.x());
        assertEquals(0, step.carryX(), 1e-9);
        assertEquals(-8, step.y());
        assertEquals(0, step.carryY(), 1e-9);
    }

    @Test
    void aSmallRemainderIsKeptWhileTheAxisStillHasWayToGo() {
        MouseCounts.Step tiny = MouseCounts.step(0.3, 0, 0.2, 0, PER_COUNT, 0f);
        assertEquals(1, tiny.x(), "too far to stay, so one count lands on it");
        assertEquals(0, tiny.carryX(), 1e-9);
        MouseCounts.Step big = MouseCounts.step(2.3, 0, 30, 0, PER_COUNT, 0f);
        assertEquals(2, big.x());
        assertEquals(0.3, big.carryX(), 1e-9);
    }

    @Test
    void bothDirectionsWork() {
        MouseCounts.Step step = MouseCounts.step(-1.6, 0.6, -5, 2, PER_COUNT, 0f);
        assertEquals(-2, step.x());
        assertEquals(0.4, step.carryX(), 1e-9);
        assertEquals(1, step.y(), "0.6 rounds to one count");
        assertEquals(-0.4, step.carryY(), 1e-9);
    }

    @Test
    void aCountTurnsAsTheGameTurnsIt() {
        // the default sensitivity (0.5): (0.5 * 0.6F + 0.2F)^3 * 8, as a float, times 0.15F (MouseHandler.turnPlayer,
        // Entity.turn)
        double s = 0.5 * 0.6F + 0.2F;
        assertEquals((float) (s * s * s * 8.0) * 0.15F, MouseCounts.degreesPerCount(0.5, false), 0);
        assertEquals(0.15, MouseCounts.degreesPerCount(0.5, false), 1e-6);
        assertEquals(0.15 / 8, MouseCounts.degreesPerCount(0.5, true), 1e-6, "a spyglass leaves out the 8");
        // the slider's ends: 0.2^3 * 8 * 0.15 and 0.8^3 * 8 * 0.15
        assertEquals(0.0096, MouseCounts.degreesPerCount(0, false), 1e-6);
        assertEquals(0.6144, MouseCounts.degreesPerCount(1, false), 1e-6);
    }

    @Test
    void aTurnHasArrivedExactlyWhenNoStepWouldMoveIt() {
        // a turn that stops must count as arrived, and one that counts as arrived must stop: in 0.9.30 the turn stopped
        // within 0.75 counts while the arrival check waited for 0.5, and a turn that stopped in between never arrived
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 20000; i++) {
            double ey = (r.nextDouble() * 4 - 2) * PER_COUNT, ep = (r.nextDouble() * 4 - 2) * PER_COUNT;
            float yaw = r.nextFloat() * 50000;
            MouseCounts.Step step = MouseCounts.step(0, 0, ey, ep, PER_COUNT, yaw);
            boolean stays = step.x() == 0 && step.y() == 0;
            assertEquals(stays, MouseCounts.arrived(ey, ep, PER_COUNT, yaw), ey + "," + ep + " at " + yaw);
        }
    }

    @Test
    void halfACountAndTheYawsRoundingIsArrived() {
        // at a yaw of 6000 a float is 0.0005 degrees wide: half a count plus that much is as near as the view gets
        double hair = Math.ulp(6000f);
        assertTrue(MouseCounts.arrived(PER_COUNT / 2 + 0.9 * hair, 0, PER_COUNT, 6000f));
        assertTrue(MouseCounts.arrived(PER_COUNT / 2 + 0.9 * hair, 0, PER_COUNT, -6000f));
        assertFalse(MouseCounts.arrived(PER_COUNT / 2 + 0.9 * hair, 0, PER_COUNT, 10f), "a small yaw is finer");
        assertFalse(MouseCounts.arrived(0, PER_COUNT / 2 + 0.9 * hair, PER_COUNT, 6000f), "the pitch never winds up");
    }

    @Test
    void offTheGridDiagonallyIsArrivedButOffInOneAxisIsNot() {
        // 0.45 counts off in both axes is 0.64 counts away in a straight line, but no whole count gets closer
        assertTrue(MouseCounts.arrived(0.45 * PER_COUNT, -0.45 * PER_COUNT, PER_COUNT, 0f));
        // 0.6 counts off in pitch alone: one count lands 0.4 away, so the turn isn't over (0.9.30 stopped here)
        assertFalse(MouseCounts.arrived(0, 0.6 * PER_COUNT, PER_COUNT, 0f));
        assertEquals(1, MouseCounts.step(0, 0, 0, 0.6 * PER_COUNT, PER_COUNT, 0f).y());
    }
}
