package dev.erebus.client.module.combat.pearl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The movement predictor against the speeds and arcs the game is known to make. */
class SelfMotionTest {
    /** A flat floor at y = 0 and nothing else. */
    private static final SelfMotion.Collide FLOOR = (x, y, z, dx, dy, dz) ->
            new double[]{dx, y + dy < 0 ? -y : dy, dz};

    private static SelfMotion.Input walk(double speed, double airSpeed, boolean sprinting, boolean jump) {
        return new SelfMotion.Input(1, 0, 1, 0f, speed, airSpeed, 0.6, jump, sprinting, 0.42, 0.08);
    }

    private static SelfMotion.State standing() {
        return new SelfMotion.State(0, 0, 0, 0, -0.0784, 0, true, 0, 0, 0);
    }

    @Test
    void walkingSettlesAtItsKnownSpeed() {
        SelfMotion.State s = SelfMotion.after(standing(), walk(0.1, 0.02, false, false), FLOOR, 60);
        // yaw 0 walks toward +z; 0.98 · 0.1 / (1 − 0.546) per tick
        assertEquals(0.98 * 0.1 / (1 - 0.546), s.mz(), 2e-3);
        assertEquals(0, s.mx(), 1e-9);
        assertTrue(s.onGround());
        assertEquals(0, s.y(), 1e-9);
    }

    @Test
    void sprintingSettlesAtItsKnownSpeed() {
        SelfMotion.State s = SelfMotion.after(standing(), walk(0.13, 0.026, true, false), FLOOR, 60);
        assertEquals(0.2806, s.mz(), 2e-3);
    }

    @Test
    void sprintPicksUpOverAFewTicks() {
        SelfMotion.Input sprint = walk(0.13, 0.026, true, false);
        SelfMotion.State s = SelfMotion.step(standing(), sprint, FLOOR);
        assertEquals(0.98 * 0.13, s.mz(), 1e-6); // the first tick moves by one push
        s = SelfMotion.after(s, sprint, FLOOR, 2);
        assertTrue(s.mz() > 0.2 && s.mz() < 0.27, "still picking up after three ticks: " + s.mz());
    }

    @Test
    void lettingGoShedsSpeedByTheGroundDrag() {
        SelfMotion.Input sprint = walk(0.13, 0.026, true, false);
        SelfMotion.State s = SelfMotion.after(standing(), sprint, FLOOR, 60);
        double before = s.vz();
        SelfMotion.State next = SelfMotion.step(s, sprint.released(), FLOOR);
        assertEquals(before, next.mz(), 1e-9); // the speed carried in moves once more
        assertEquals(before * 0.546, next.vz(), 1e-9);
        SelfMotion.State later = SelfMotion.after(next, sprint.released(), FLOOR, 10);
        assertTrue(later.mz() < 0.001, "stopped after a few ticks: " + later.mz());
    }

    @Test
    void aJumpRisesAndLandsTwelveTicksLater() {
        SelfMotion.Input jump = walk(0.1, 0.02, false, true);
        SelfMotion.State s = SelfMotion.step(standing(), jump, FLOOR);
        assertEquals(0.42, s.my(), 1e-9);
        assertFalse(s.onGround());
        SelfMotion.Input still = jump.released();
        double top = s.y();
        int air = 1;
        while (!s.onGround() && air < 40) {
            s = SelfMotion.step(s, still, FLOOR);
            top = Math.max(top, s.y());
            air++;
        }
        assertEquals(12, air, "a plain jump is 12 ticks in the air");
        assertEquals(1.2522, top, 1e-3); // the known jump height
        assertEquals(0, s.y(), 1e-9);
        assertEquals(-0.0784, s.vy(), 1e-9);
    }

    @Test
    void aSprintJumpAddsAKickAlongTheYaw() {
        SelfMotion.Input sprint = walk(0.13, 0.026, true, false);
        SelfMotion.State s = SelfMotion.after(standing(), sprint, FLOOR, 60);
        SelfMotion.State jumped = SelfMotion.step(s, walk(0.13, 0.026, true, true), FLOOR);
        assertEquals(s.vz() + 0.2 + 0.98 * 0.13, jumped.mz(), 1e-6);
    }

    @Test
    void diagonalKeysReachTheSquaresCorner() {
        double[] k = SelfMotion.keys(1, 1, 1);
        // 0.98 · √2 stretched past 1 is clamped to 1 along the diagonal: each axis gets 1/√2
        assertEquals(Math.sqrt(0.5), k[0], 1e-9);
        assertEquals(Math.sqrt(0.5), k[1], 1e-9);
        double[] sneak = SelfMotion.keys(0, 1, 0.3);
        assertEquals(0.98 * 0.3, sneak[1], 1e-9);
    }
}
