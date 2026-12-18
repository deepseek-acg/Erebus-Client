package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.combat.bow.InputGuess.Keys;
import dev.erebus.client.module.combat.bow.MotionTrack.Sample;
import dev.erebus.client.module.combat.crystal.FlightModel;
import dev.erebus.client.module.combat.crystal.FlightModel.Floor;
import dev.erebus.client.module.combat.crystal.FlightModel.State;
import org.junit.jupiter.api.Test;

class InputGuessTest {
    private static final Floor FLAT = (x, y, z) -> 0.0;
    private static final double SQRT_HALF = Math.sqrt(0.5);

    private static Sample sample(int tick, State s, boolean sprint, boolean sneak, int hurt) {
        return new Sample(tick, s.x(), s.y(), s.z(), s.onGround(), 0f, sprint, sneak, hurt);
    }

    /** Settles on flat ground with no keys, then pushes for {@code ticks} and returns the last three samples. */
    private static Keys infer(double ix, double iz, boolean sprint, int ticks) {
        State s = new State(0, 0, 0, 0, 0, 0, true);
        Sample a = sample(0, s, sprint, false, 0);
        s = FlightModel.step(s, FLAT, ix, iz);
        Sample b = sample(1, s, sprint, false, 0);
        for (int i = 2; i < ticks; i++) {
            a = b;
            s = FlightModel.step(s, FLAT, ix, iz);
            b = sample(i, s, sprint, false, 0);
        }
        s = FlightModel.step(s, FLAT, ix, iz);
        return InputGuess.infer(a, b, sample(ticks, s, sprint, false, 0));
    }

    @Test
    void strafeLeftIsInferred() {
        Keys k = infer(0.1, 0, false, 8);
        assertEquals(1, k.strafe());
        assertEquals(0, k.forward());
        assertFalse(k.pushed());
    }

    @Test
    void sprintForwardIsInferred() {
        Keys k = infer(0, 0.13, true, 8);
        assertEquals(1, k.forward());
        assertEquals(0, k.strafe());
        assertTrue(k.sprint());
    }

    @Test
    void diagonalIsInferred() {
        Keys k = infer(0.13 * SQRT_HALF, 0.13 * SQRT_HALF, true, 8);
        assertEquals(1, k.forward());
        assertEquals(1, k.strafe());
    }

    @Test
    void jumpIsInferred() {
        State s = new State(0, 0, 0, 0, 0, 0, true);
        Sample a = sample(0, s, false, false, 0);
        Sample b = sample(1, s, false, false, 0);
        Sample c = sample(2, new State(0, 0.42, 0, 0, 0.33, 0, false), false, false, 0);
        assertTrue(InputGuess.infer(a, b, c).jump());
    }

    @Test
    void noKeysWhileSliding() {
        State s = new State(0, 0, 0, 0.3, 0, 0, true);
        Sample a = sample(0, s, false, false, 0);
        s = FlightModel.step(s, FLAT);
        Sample b = sample(1, s, false, false, 0);
        s = FlightModel.step(s, FLAT);
        Keys k = InputGuess.infer(a, b, sample(2, s, false, false, 0));
        assertEquals(0, k.forward());
        assertEquals(0, k.strafe());
        assertFalse(k.jump());
    }

    @Test
    void knockbackIsNotKeys() {
        State s = new State(0, 0, 0, 0, 0, 0, true);
        Sample a = sample(0, s, false, false, 0);
        s = FlightModel.step(s, FLAT);
        Sample b = sample(1, s, false, false, 0);
        s = FlightModel.step(s, FLAT, 0.4, 0);
        Keys k = InputGuess.infer(a, b, sample(2, s, false, false, 10));
        assertTrue(k.pushed());
        assertEquals(0, k.strafe());
        assertEquals(0, k.forward());
        assertFalse(k.jump());
    }

    @Test
    void smallKickWithHurtTimeIsNotKeys() {
        State s = new State(0, 0, 0, 0, 0, 0, true);
        Sample a = sample(0, s, false, false, 0);
        s = FlightModel.step(s, FLAT);
        Sample b = sample(1, s, false, false, 0);
        // a +0.1 push alone would read as the A key; only the hurt flag marks it as a knock
        s = FlightModel.step(s, FLAT, 0.1, 0);
        Keys k = InputGuess.infer(a, b, sample(2, s, false, false, 10));
        assertTrue(k.pushed());
        assertEquals(0, k.strafe());
    }

    @Test
    void yawRotatesTheKeys() {
        // yaw 90 faces -x, so A (left) pushes +z
        Sample a = new Sample(0, 0, 0, 0, true, 90f, false, false, 0);
        Sample b = new Sample(1, 0, 0, 0, true, 90f, false, false, 0);
        Sample c = new Sample(2, 0, 0, 0.1, true, 90f, false, false, 0);
        Keys k = InputGuess.infer(a, b, c);
        assertEquals(1, k.strafe());
        assertEquals(0, k.forward());
    }

    @Test
    void sprintJumpIsInferred() {
        Sample a = sample(0, new State(0, 0, 0, 0, 0, 0, true), true, false, 0);
        Sample b = sample(1, new State(0, 0, 0, 0, 0, 0, true), true, false, 0);
        // sprint push 0.13 plus the 0.2 jump boost along the facing
        Sample c = sample(2, new State(0, 0.42, 0.33, 0, 0.33, 0, false), true, false, 0);
        Keys k = InputGuess.infer(a, b, c);
        assertEquals(1, k.forward());
        assertEquals(0, k.strafe());
        assertTrue(k.jump());
        assertFalse(k.pushed());
    }

    @Test
    void airborneTickIsInferred() {
        State s = new State(0, 5, 0, 0, 0, 0, false);
        Sample a = sample(0, s, false, false, 0);
        s = FlightModel.step(s, FLAT);
        Sample b = sample(1, s, false, false, 0);
        s = FlightModel.step(s, FLAT, 0.1, 0);
        Keys k = InputGuess.infer(a, b, sample(2, s, false, false, 0));
        assertEquals(1, k.strafe());
        assertEquals(0, k.forward());
        assertFalse(k.pushed());
    }
}
