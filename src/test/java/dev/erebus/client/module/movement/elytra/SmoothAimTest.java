package dev.erebus.client.module.movement.elytra;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the aim a flight eases towards, including the ±180° seam and the pitch limit. */
class SmoothAimTest {
    private static final double TICK = 0.05;

    @Test
    void itStartsWhereThePlayerLooks() {
        SmoothAim aim = new SmoothAim();
        assertFalse(aim.started());
        aim.start(90, 10);
        assertTrue(aim.started());
        assertEquals(90, aim.yaw(), 1e-4);
        assertEquals(10, aim.pitch(), 1e-4);
    }

    @Test
    void itClosesPartOfTheGapEveryStep() {
        SmoothAim aim = new SmoothAim();
        aim.start(0, 0);
        aim.step(30, 20, 0.1, TICK);
        double fraction = 1 - Math.exp(-TICK / 0.1);
        assertEquals(30 * fraction, aim.yaw(), 1e-4);
        assertEquals(20 * fraction, aim.pitch(), 1e-4);
        // and it keeps closing the gap, never passing the target
        for (int i = 0; i < 40; i++) aim.step(30, 20, 0.1, TICK);
        assertEquals(30, aim.yaw(), 1e-4);
        assertEquals(20, aim.pitch(), 1e-4);
    }

    @Test
    void itTurnsTheShortWayAcrossTheSeam() {
        SmoothAim aim = new SmoothAim();
        aim.start(170, 0);
        aim.step(-170, 0, 0.1, TICK);
        // 20° forwards over ±180°, not 340° backwards: the signed change from 170 is small and positive
        double moved = ((aim.yaw() - 170 + 540) % 360) - 180;
        assertTrue(moved > 0 && moved < 10, "a small step round the seam, not most of the circle: " + moved);
    }

    @Test
    void itKeepsThePitchInsideWhatTheGameAccepts() {
        SmoothAim aim = new SmoothAim();
        aim.start(0, 0);
        aim.step(0, 140, 0.05, TICK);
        assertTrue(aim.pitch() <= 90);
        for (int i = 0; i < 40; i++) aim.step(0, 140, 0.05, TICK);
        assertEquals(90, aim.pitch(), 1e-4);
        for (int i = 0; i < 40; i++) aim.step(0, -140, 0.05, TICK);
        assertEquals(-90, aim.pitch(), 1e-4);
    }

    @Test
    void aLongerStepClosesMoreAndABadStepDoesNotMoveIt() {
        SmoothAim fast = new SmoothAim();
        SmoothAim slow = new SmoothAim();
        fast.start(0, 0);
        slow.start(0, 0);
        fast.step(40, 0, 0.2, 0.1);
        slow.step(40, 0, 0.2, 0.05);
        assertTrue(fast.yaw() > slow.yaw(), "a longer tick closes more of the gap");
        fast.step(40, 30, 0, TICK); // no time constant: it snaps rather than staying put
        assertEquals(30, fast.pitch(), 1e-4);
        fast.step(40, 60, 0.2, 0); // no time passed: nothing moves
        assertEquals(30, fast.pitch(), 1e-4);
    }

    @Test
    void resetMakesTheNextStepBeginAfresh() {
        SmoothAim aim = new SmoothAim();
        aim.start(0, 0);
        for (int i = 0; i < 20; i++) aim.step(90, 0, 0.1, TICK);
        aim.reset();
        assertFalse(aim.started());
        aim.start(10, 5);
        aim.step(10, 5, 0.1, TICK);
        assertEquals(10, aim.yaw(), 1e-4);
        assertEquals(5, aim.pitch(), 1e-4);
    }
}
