package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.erebus.client.module.combat.bow.MotionTrack.Sample;
import dev.erebus.client.module.combat.crystal.FlightModel;
import dev.erebus.client.module.combat.crystal.FlightModel.Floor;
import dev.erebus.client.module.combat.crystal.FlightModel.State;
import org.junit.jupiter.api.Test;

class BowAimTest {
    private static final Floor FLAT = (x, y, z) -> 0.0;

    private static Sample sample(int tick, State s) {
        return new Sample(tick, s.x(), s.y(), s.z(), s.onGround(), 0f, false, false, 0);
    }

    /** The state rebuilt from two samples steps to the same place as the real body, on the ground and in the air. */
    private static void assertContinues(State start, double ix, double iz, int before) {
        State s = start;
        for (int i = 0; i < before; i++) s = FlightModel.step(s, FLAT, ix, iz);
        Sample b = sample(0, s);
        s = FlightModel.step(s, FLAT, ix, iz);
        Sample c = sample(1, s);
        State real = FlightModel.step(s, FLAT, ix, iz);
        State guessed = FlightModel.step(BowAim.state(b, c), FLAT, ix, iz);
        assertEquals(real.x(), guessed.x(), 1e-9);
        assertEquals(real.y(), guessed.y(), 1e-9);
        assertEquals(real.z(), guessed.z(), 1e-9);
    }

    @Test
    void walkingStateContinuesTheWalk() {
        assertContinues(new State(0, 0, 0, 0, 0, 0, true), 0.1, 0.05, 6);
    }

    @Test
    void airborneStateContinuesTheArc() {
        assertContinues(new State(0, 0, 0, 0.2, 0.42, 0, true), 0.02, 0, 2);
    }
}
