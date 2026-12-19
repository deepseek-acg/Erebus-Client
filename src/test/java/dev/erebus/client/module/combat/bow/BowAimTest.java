package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.combat.bow.InputGuess.Keys;
import dev.erebus.client.module.combat.bow.MotionTrack.Sample;
import dev.erebus.client.module.combat.crystal.FlightModel;
import dev.erebus.client.module.combat.crystal.FlightModel.Floor;
import dev.erebus.client.module.combat.crystal.FlightModel.State;
import java.util.List;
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

    private static Sample hurt(int tick, State s, int hurtTime) {
        return new Sample(tick, s.x(), s.y(), s.z(), s.onGround(), 0f, false, false, hurtTime);
    }

    @Test
    void knockArcTeachesNothing() {
        // a standing target hit on tick 3: knocked 0.4 back and 0.4 up, hurt time 10 on the tick after, down by one a
        // tick; positions arrive every second tick
        MotionTrack m = new MotionTrack();
        Habits h = new Habits(1);
        State still = new State(0, 0, 0, 0, 0, 0, true);
        int learned = BowAim.learn(m, h, hurt(0, still, 0)) + BowAim.learn(m, h, hurt(2, still, 0));
        State s = new State(0, 0, 0, 0.4, 0.4, 0, true);
        for (int tick = 4; tick <= 14; tick++) {
            s = FlightModel.step(s, FLAT);
            if (tick % 2 == 0) learned += BowAim.learn(m, h, hurt(tick, s, 14 - tick));
        }
        assertEquals(0, learned);
        assertEquals(0, h.heldFor()); // no tick reached the habits, so none counted as moving
        assertEquals(0, h.walkedFor());
        assertEquals(0.02, h.stopChance(0), 1e-12);
        assertEquals(0.03, h.jumpChance(), 1e-12);
    }

    @Test
    void spanAfterATeleportTeachesNothing() {
        MotionTrack m = new MotionTrack();
        Habits h = new Habits(1);
        State here = new State(0, 0, 0, 0, 0, 0, true);
        // a short lag-back, under the 3 blocks a tick past which the track starts again
        State there = new State(5, 0, 0, 0, 0, 0, true);
        for (int tick = 0; tick <= 6; tick += 2) BowAim.learn(m, h, hurt(tick, here, 0));
        BowAim.learn(m, h, hurt(8, there, 0));
        int held = h.heldFor();
        // the span 8 -> 10 carries the teleport 6 -> 8 in as its move
        assertEquals(0, BowAim.learn(m, h, hurt(10, there, 0)));
        assertEquals(held, h.heldFor());
        // the span 8 -> 10 reads as pushed for carrying the teleport, so the one after it is skipped too; then the
        // standing target is learned again
        assertEquals(0, BowAim.learn(m, h, hurt(12, there, 0)));
        assertEquals(2, BowAim.learn(m, h, hurt(14, there, 0)));
        assertEquals(0, h.current().strafe());
        assertEquals(0, h.current().forward());
    }

    @Test
    void walkingStateContinuesTheWalk() {
        assertContinues(new State(0, 0, 0, 0, 0, 0, true), 0.1, 0.05, 6);
    }

    @Test
    void airborneStateContinuesTheArc() {
        assertContinues(new State(0, 0, 0, 0.2, 0.42, 0, true), 0.02, 0, 2);
    }

    @Test
    void jitteredWalkerReadsAsOneHeldKey() {
        // a steady A walker whose positions, two server ticks apart, arrive 3, 1, 3, 1 client ticks apart
        State s = new State(0, 0, 0, 0, 0, 0, true);
        for (int i = 0; i < 30; i++) s = FlightModel.step(s, FLAT, 0.1, 0);
        MotionTrack m = new MotionTrack();
        Habits h = new Habits(1);
        int learned = 0;
        for (int real = 0; real <= 40; real++) {
            if (real % 2 == 0) learned += BowAim.learn(m, h, sample(real + (real % 4 == 2 ? 1 : 0), s));
            s = FlightModel.step(s, FLAT, 0.1, 0);
        }
        assertTrue(learned >= 30, "learned " + learned);
        assertEquals(learned, h.heldFor()); // a stop, a reversal or a skipped push would break the hold
        assertEquals(1, h.current().strafe());
        assertEquals(0, h.current().forward());
        // one unbroken walk and no stop: the prior answers at its length
        assertEquals(learned, h.walkedFor());
        assertEquals(1.0 / (50 + learned), h.stopChance(learned), 1e-12);
        assertEquals(1.0 / (10 + 6), h.switchChance(6), 1e-12);
    }

    @Test
    void walkerWhoseFirstGapIsOneTickLearnsNoStops() {
        // packets every 2 ticks of game time reach the client 1, 3, 1, 3 ticks apart; the first moved gap of 1 used to
        // lock the update interval at 1, so every 3-tick span read as a slowdown and counted as a stop
        State s = new State(0, 0, 0, 0, 0, 0, true);
        for (int i = 0; i < 30; i++) s = FlightModel.step(s, FLAT, 0.1, 0);
        MotionTrack m = new MotionTrack();
        Habits h = new Habits(1);
        int learned = 0;
        for (int real = 0; real <= 40; real++) {
            if (real % 2 == 0) {
                int client = real % 4 == 2 ? real - 1 : real;
                learned += BowAim.learn(m, h, sample(client, s));
            }
            s = FlightModel.step(s, FLAT, 0.1, 0);
        }
        assertTrue(learned >= 30, "learned " + learned);
        assertEquals(1, h.current().strafe());
        // one unbroken walk and no stop: the prior answers at its length
        assertEquals(learned, h.walkedFor());
        assertEquals(1.0 / (50 + learned), h.stopChance(learned), 1e-12);
    }

    @Test
    void oneJumpCountsOnceOverItsSpan() {
        MotionTrack m = new MotionTrack();
        Habits h = new Habits(1);
        BowAim.learn(m, h, new Sample(0, 0, 0, 0, true, 0f, false, false, 0));
        BowAim.learn(m, h, new Sample(2, 0, 0, 0, true, 0f, false, false, 0));
        assertEquals(2, BowAim.learn(m, h, new Sample(4, 0, 0.75, 0, false, 0f, false, false, 0)));
        // one jump in two ground ticks, against the 0.03 prior
        assertEquals(0.03 * (1 - 2.0 / 17) + 0.5 * (2.0 / 17), h.jumpChance(), 1e-12);
    }

    @Test
    void launchDelayLeadsAsLongAsTheRoundTrip() {
        assertEquals(BowAim.lead(4, 1, 0) + 2, BowAim.lead(4, 1, 2));
        assertEquals(7, BowAim.lead(4, 1, 2));
    }

    /** Real jump arc heights (y after each tick of a jump from the ground), 0 once back down. */
    private static final double[] ARC = {0.42, 0.7532, 1.0013, 1.1661, 1.2492, 1.2492, 1.1661, 1.0013, 0.7532, 0.42, 0};

    private static Sample at(int tick, double y, boolean ground) {
        return new Sample(tick, 0, y, 0, ground, 0f, false, false, 0);
    }

    @Test
    void aHopperArrivingAndRisingTwiceIsHopping() {
        MotionTrack m = new MotionTrack();
        Habits h = new Habits(1);
        int tick = 0;
        BowAim.learn(m, h, at(tick, 0, true));
        BowAim.learn(m, h, at(tick += 2, 0, true));
        // a ground arrival, then a rise over 0.3 on the next arrival, twice, 2 ticks apart
        for (int hop = 0; hop < 2; hop++) {
            BowAim.learn(m, h, at(tick += 2, ARC[1], false));
            for (int i = 3; i < ARC.length; i += 2) BowAim.learn(m, h, at(tick += 2, ARC[i], i == ARC.length - 1));
            BowAim.learn(m, h, at(tick += 2, 0, true));
        }
        BowAim.learn(m, h, at(tick += 2, ARC[1], false));
        assertTrue(h.hopping());
    }

    @Test
    void aWalkerThatJumpsOnceIsNotHopping() {
        MotionTrack m = new MotionTrack();
        Habits h = new Habits(1);
        int tick = 0;
        BowAim.learn(m, h, at(tick, 0, true));
        BowAim.learn(m, h, at(tick += 2, 0, true));
        BowAim.learn(m, h, at(tick += 2, ARC[1], false));
        for (int i = 3; i < ARC.length; i += 2) BowAim.learn(m, h, at(tick += 2, ARC[i], i == ARC.length - 1));
        // lands and walks on the ground
        for (int i = 0; i < 4; i++) BowAim.learn(m, h, at(tick += 2, 0, true));
        assertFalse(h.hopping());
    }

    /** A bridge along +z ending at z = -1: a player-wide footprint (z ± 0.3) stands on it while z is above -1.3. */
    private static final Floor BRIDGE_END = (x, y, z) -> z + 0.3 > -1 && y + 1e-3 >= 0 ? 0 : Double.NEGATIVE_INFINITY;

    /** The futures of a target at the bridge end walking backwards (S, facing +z), with or without sneak. */
    private static List<Futures.Path> bridgeEnd(boolean sneak, boolean holdsBlock) {
        Keys back = new Keys(-1, 0, false, false, sneak, false);
        Habits h = new Habits(1);
        for (int i = 0; i < 40; i++) h.add(back, true);
        double v = sneak ? -0.036 : -0.12;
        State edge = new State(0, 0, -1.2, 0, 0, v, true);
        Sample c = new Sample(0, edge.x(), edge.y(), edge.z(), true, 0f, false, sneak, 0);
        return Futures.roll(edge, 0, h, BowAim.rollFloor(BRIDGE_END, c, holdsBlock), 20);
    }

    @Test
    void aBridgerWalkingBackStaysAtBridgeHeight() {
        // it places the next block under itself as it goes, so no path drops off the end of today's blocks
        for (boolean sneak : new boolean[]{false, true}) {
            for (Futures.Path p : bridgeEnd(sneak, true)) {
                for (int t = 0; t < p.y().length; t++) {
                    assertTrue(p.y()[t] >= -1e-9, p.kind() + " sneak " + sneak + " tick " + t + ": y=" + p.y()[t]);
                }
                // the jump path may still be in the air at the horizon; every other one ends on the bridge level
                if (!p.kind().equals("jump")) assertEquals(0, p.y()[p.y().length - 1], 1e-9, p.kind() + " " + sneak);
            }
        }
    }

    @Test
    void aWalkerWithoutABlockStillFallsOffTheEdge() {
        Futures.Path keep = bridgeEnd(false, false).stream().filter(p -> p.kind().equals("keep")).findFirst()
                .orElseThrow();
        assertTrue(keep.y()[keep.y().length - 1] < -1, "y=" + keep.y()[keep.y().length - 1]);
    }

    @Test
    void anAirborneTargetKeepsTodaysFloor() {
        // in the air it places nothing under itself: the level it would keep is not known
        Sample c = new Sample(0, 0, 1, -2, false, 0f, false, false, 0);
        assertEquals(Double.NEGATIVE_INFINITY, BowAim.rollFloor(BRIDGE_END, c, true).below(0, 1, -2));
    }

    @Test
    void theNearestEightInRangeAreTracked() {
        // twelve players 3, 6, ... 36 blocks away, listed out of order, with a 30-block range
        List<Double> far = new java.util.ArrayList<>();
        for (int i = 12; i >= 1; i--) far.add(3.0 * i);
        List<Double> picked = BowAim.nearest(far, d -> d * d, 30);
        assertEquals(List.of(3.0, 6.0, 9.0, 12.0, 15.0, 18.0, 21.0, 24.0), picked);
        // fewer in range than the cap: only those in range
        assertEquals(List.of(3.0, 6.0), BowAim.nearest(far, d -> d * d, 7));
    }

    /** A sprint-jumper's real states, one per tick from the take-off, holding a sprint push along x. */
    private static List<State> sprintJump() {
        List<State> states = new java.util.ArrayList<>();
        State s = new State(0, 0, 0, 0.3, 0.42, 0, true);
        states.add(s);
        for (int t = 0; t < 14; t++) {
            s = FlightModel.step(s, FLAT, 0.13, 0);
            states.add(s);
        }
        return states;
    }

    @Test
    void aLandingSpanCarriesTheAirDrag() {
        // positions every second tick, the landing tick among them: the span's moves all began in the air, so the
        // carried velocity is the move times air drag, not ground drag (a hopper read about 40% too slow)
        List<State> real = sprintJump();
        int landing = 1;
        while (!real.get(landing).onGround()) landing++;
        State prev = real.get(landing - 2), c = real.get(landing);
        assertFalse(prev.onGround());
        State guessed = BowAim.state(sample(landing - 2, prev), sample(landing, c));
        assertEquals(c.vx(), guessed.vx(), 0.02 * c.vx(), "vx");
        assertEquals(0, guessed.vy(), 1e-12);
        assertTrue(guessed.onGround());
    }

    @Test
    void aTakeOffSpanCarriesTheArc() {
        // the arrival before the jump is on the ground, the next one two ticks later in the air: the last tick of
        // the span began in the air, and its rise is the last move of the arc, not the span's mean
        List<State> real = sprintJump();
        Sample ground = sample(0, real.get(0)), up = sample(2, real.get(2));
        State guessed = BowAim.state(ground, up);
        assertEquals(real.get(2).vy(), guessed.vy(), 1e-9, "vy");
        assertEquals(real.get(2).vx(), guessed.vx(), 0.1 * real.get(2).vx(), "vx");
        assertFalse(guessed.onGround());
    }
}
