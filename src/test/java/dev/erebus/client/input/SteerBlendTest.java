package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the yield/calm envelopes, and that pushing against a turn is smooth and never fights back. */
class SteerBlendTest {
    private static final double PER_COUNT = 0.15;
    private static final double DT = 1 / 60.0;

    @Test
    void zeroInputLeavesTheEnvelopesAlone() {
        SteerBlend.State s = SteerBlend.step(SteerBlend.State.NONE, 0, 0, PER_COUNT, DT);
        assertEquals(0, s.yield(), 0);
        assertEquals(0, s.calm(), 0);
        SteerBlend.State fromNull = SteerBlend.step(null, 0, 0, PER_COUNT, DT);
        assertEquals(0, fromNull.yield(), 0);
        assertEquals(0, fromNull.calm(), 0);
    }

    @Test
    void movingTowardTheTargetDoesNotYieldButCalmsTheHand() {
        SteerBlend.State s = SteerBlend.step(SteerBlend.State.NONE, 0, PER_COUNT, PER_COUNT, DT);
        assertEquals(0, s.yield(), 0);
        assertEquals(1, s.calm(), 1e-12);
        // half a count is half calm; a few counts are fully calm
        SteerBlend.State half = SteerBlend.step(SteerBlend.State.NONE, 0, PER_COUNT * 0.5, PER_COUNT, DT);
        assertEquals(0.5, half.calm(), 1e-12);
        SteerBlend.State lots = SteerBlend.step(SteerBlend.State.NONE, 0, PER_COUNT * 5, PER_COUNT, DT);
        assertEquals(1, lots.calm(), 1e-12);
    }

    @Test
    void anyMovementNotMostlyTowardTakesTheWholeStep() {
        assertEquals(1.0, SteerBlend.MAX_YIELD, "the player's mouse gets the whole frame when it does not help the turn");
        SteerBlend.State weak = SteerBlend.step(SteerBlend.State.NONE, 0.2, 0.2, PER_COUNT, DT);
        SteerBlend.State mid = SteerBlend.step(SteerBlend.State.NONE, 1.0, 1.0, PER_COUNT, DT);
        SteerBlend.State hard = SteerBlend.step(SteerBlend.State.NONE, 1000, 1000, PER_COUNT, DT);
        assertEquals(SteerBlend.MAX_YIELD, weak.yield(), 1e-12, "even a slow opposing nudge leaves no module step");
        assertEquals(SteerBlend.MAX_YIELD, mid.yield(), 1e-12);
        assertEquals(SteerBlend.MAX_YIELD, hard.yield(), 1e-12);
        assertEquals(0, SteerBlend.step(SteerBlend.State.NONE, 0, PER_COUNT, PER_COUNT, DT).yield(), 0,
                "movement mostly towards the target lets the module add its step");
    }

    @Test
    void opposeDegreesTakesTheWholeStepUnlessMostlyTowardTheGoal() {
        assertEquals(0, SteerBlend.opposeDegrees(0, 0, 1, 0), 0);
        assertEquals(0, SteerBlend.opposeDegrees(1, 0, 1, 0), 1e-12);
        // 50 degrees off the goal is still mostly towards it (cos 50 > 0.5)
        assertEquals(0, SteerBlend.opposeDegrees(Math.cos(Math.toRadians(50)), Math.sin(Math.toRadians(50)), 1, 0), 1e-9);
        // 61 degrees off is not: it takes the whole frame, as does every larger angle
        assertEquals(1, SteerBlend.opposeDegrees(Math.cos(Math.toRadians(61)), Math.sin(Math.toRadians(61)), 1, 0), 1e-9);
        assertEquals(1, SteerBlend.opposeDegrees(0, 1, 1, 0), 1e-9, "sideways movement takes the frame");
        assertEquals(1, SteerBlend.opposeDegrees(-1, 0, 1, 0), 1e-9, "movement against the goal takes the frame");
        assertEquals(Math.sqrt(2), SteerBlend.opposeDegrees(-1, -1, 1, 0), 1e-9);
    }

    @Test
    void yieldIsImmediateAndFadesSmoothlyAfterThePlayerStops() {
        SteerBlend.State s = SteerBlend.step(SteerBlend.State.NONE, 2.0, 2.0, PER_COUNT, DT);
        assertEquals(SteerBlend.MAX_YIELD, s.yield(), 1e-12);
        double peak = s.yield();
        for (double t = 0; t < 3 * SteerBlend.RELEASE_SECONDS; t += DT) {
            s = SteerBlend.step(s, 0, 0, PER_COUNT, DT);
        }
        assertTrue(s.yield() < peak * 0.1, "about 90% gone after 3 release times: " + s.yield());
        for (double t = 0; t < 3 * SteerBlend.RELEASE_SECONDS; t += DT) {
            s = SteerBlend.step(s, 0, 0, PER_COUNT, DT);
        }
        assertTrue(s.yield() < 0.01, "close to zero later: " + s.yield());

        SteerBlend.State c = SteerBlend.step(SteerBlend.State.NONE, 0, PER_COUNT, PER_COUNT, DT);
        assertEquals(1, c.calm(), 1e-12);
        for (double t = 0; t < 3 * SteerBlend.CALM_SECONDS; t += DT) {
            c = SteerBlend.step(c, 0, 0, PER_COUNT, DT);
        }
        assertTrue(c.calm() < 0.1, "calm fades too: " + c.calm());
    }

    @Test
    void pushingAgainstATurnMovesSmoothlyWithoutReversals() {
        for (double push : new double[]{0.5, 1.0, 1.5}) {
            double error = 30;
            SteerBlend.State state = SteerBlend.State.NONE;
            double previous = 0;
            for (int i = 0; i < 120 && error > 0.5; i++) {
                double userStep = push * profileStep(error); // pushing away from the target raises the remaining error
                double after = error + userStep;
                SteerBlend.State next = SteerBlend.step(state, userStep, userStep, PER_COUNT, DT);
                assertEquals(SteerBlend.MAX_YIELD, next.yield(), 1e-12, "pushing back takes the whole frame");
                double aura = Math.min(profileStep(after) * (1 - next.yield()), after);
                double change = userStep - aura; // signed change of the remaining error this frame
                assertTrue(Math.abs(change) > 1e-9, "push " + push + " frame " + i + " moved nowhere");
                if (i > 0) {
                    assertTrue(change * previous > 0, "push " + push + " reversed at frame " + i
                            + ": " + change + " after " + previous);
                }
                previous = change;
                error = after - aura;
                state = next;
            }

            // the player lets go: the turn finishes smoothly, without ever overshooting the target
            for (int i = 0; i < 1200 && error > 0.1; i++) {
                SteerBlend.State next = SteerBlend.step(state, 0, 0, PER_COUNT, DT);
                double aura = Math.min(profileStep(error) * (1 - next.yield()), error);
                assertTrue(aura > 0, "push " + push + " still turns toward the target after release");
                assertTrue(aura <= error, "push " + push + " never overshoots");
                assertTrue(next.yield() <= state.yield() + 1e-12, "push " + push + " yield fades after release");
                error -= aura;
                state = next;
            }
            assertTrue(error <= 0.1, "push " + push + " returned to the target: " + error);
        }
    }

    @Test
    void reachingOrCrossingTheTargetClearsOldYieldButKeepsCalm() {
        SteerBlend.State pushed = SteerBlend.step(SteerBlend.State.NONE, 1000, 1000, PER_COUNT, DT);
        assertEquals(SteerBlend.MAX_YIELD, pushed.yield(), 0.01);
        assertEquals(1, pushed.calm(), 1e-12);
        SteerBlend.State crossed = SteerBlend.resetYield(pushed, PER_COUNT, PER_COUNT, DT);
        assertEquals(0, crossed.yield(), 0, "an old push's yield ends at once on the crossing frame");
        assertEquals(1, crossed.calm(), 1e-12, "calm still follows the player's hand");
        SteerBlend.State stopped = SteerBlend.resetYield(pushed, 0, PER_COUNT, DT);
        assertEquals(0, stopped.yield(), 0);
        assertTrue(stopped.calm() < pushed.calm(), "calm decays when the mouse stops");
        assertEquals(0, SteerBlend.resetYield(null, PER_COUNT, PER_COUNT, DT).yield(), 0);
    }

    @Test
    void aStoppedTurnResumesOnlyNearItsViewAndBriefly() {
        long t0 = 5_000_000_000L;
        assertTrue(MouseSim.canResume(t0, t0 + 179_000_000L, 10f, 20f, 29f, 20f));
        assertFalse(MouseSim.canResume(t0, t0 + 181_000_000L, 10f, 20f, 29f, 20f));
        assertFalse(MouseSim.canResume(t0, t0 + 10_000_000L, 10f, 20f, 31f, 20f));
        // yaw wraps: 350 to 9 is 19 degrees, not 341
        assertTrue(MouseSim.canResume(t0, t0 + 10_000_000L, 350f, 20f, 9f, 20f));
        assertFalse(MouseSim.canResume(0L, t0, 10f, 20f, 10f, 20f));
    }

    /** Crystal Aura's default plain profile law for one frame at 60 fps, in degrees (no hand noise). */
    private static double profileStep(double error) {
        double move = Math.max(error * (1 - Math.exp(-30 * DT)), 200 * DT);
        return Math.min(Math.min(move, 1800 * DT), error);
    }
}
