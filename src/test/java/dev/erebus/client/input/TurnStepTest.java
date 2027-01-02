package dev.erebus.client.input;

import dev.erebus.client.module.combat.HitFlick;
import dev.erebus.client.module.movement.BridgeMath;
import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The simulated mouse's step, frame by frame, with the player's own hand on the mouse as well. */
class TurnStepTest {
    /** Degrees per count at the game's default sensitivity. */
    private static final double PER_COUNT = MouseCounts.degreesPerCount(0.5, false);
    private static final double[] RATES = {60, 144, 240};
    /** Auto Shield's turn: the one a moving mouse held up for half a second. */
    private static final MouseSim.Profile SHIELD = new MouseSim.Profile(1400, 120, 14, 0.15f, 0f, 1.5f, 1e9f);

    @Test
    void aMovingHandNeverTakesAnythingFromTheTurnsOwnStep() {
        double fine = 0.01; // small counts, so rounding to whole ones hides nothing
        MouseSim.Profile straight = new MouseSim.Profile(1400, 120, 14, 0f, 0f, 1.5f, 1e9f);
        for (double fps : RATES) {
            double dt = 1 / fps, push = 60 * dt;
            for (double[] user : new double[][]{{0, push}, {0, -push}, {-push, 0}, {-push, push}}) {
                HandTurn hand = HandTurn.rest(0, 0.36f, new Random(1));
                TurnStep step = new TurnStep();
                double yaw = 90, pitch = 0, elapsed = 0;
                for (int i = 0; Math.hypot(yaw, pitch) > 5 && i < fps * 2; i++) {
                    elapsed += dt;
                    var turn = new TurnStep.Turn(straight, hand, false, elapsed, 90, 1);
                    double still = TurnStep.length(turn, Math.hypot(yaw, pitch), dt, 1);
                    int[] own = step.frame(turn, yaw, pitch, user[0], user[1], fine, 0f, dt);
                    double moved = Math.hypot(own[0], own[1]) * fine;
                    assertTrue(moved >= still - 1.5 * fine, "fps " + fps + " push " + user[0] + "," + user[1]
                            + " frame " + i + ": " + moved + " of " + still);
                    yaw -= user[0] + own[0] * fine;
                    pitch -= user[1] + own[1] * fine;
                }
                assertTrue(Math.hypot(yaw, pitch) <= 5, "the turn never got there: " + yaw + ", " + pitch);
            }
        }
    }

    @Test
    void aTurnStillLandsOnTimeWhileTheMouseMoves() {
        for (double fps : RATES) {
            for (int seed = 0; seed < 20; seed++) {
                double still = seconds(SHIELD, 90, 30, fps, seed, 0, 0);
                for (double[] push : new double[][]{{0, 60}, {0, -60}, {-60, 0}}) {
                    double moving = seconds(SHIELD, 90, 30, fps, seed, push[0], push[1]);
                    assertTrue(moving <= still + 0.05, "fps " + fps + " seed " + seed + " push " + push[0] + ","
                            + push[1] + ": " + moving + " s against " + still + " s");
                }
            }
        }
    }

    @Test
    void aHandThatReachesOrPassesTheTargetGetsNothingAddedThatFrame() {
        for (double user : new double[]{2, 2.5, 10}) {
            TurnStep step = new TurnStep();
            var turn = new TurnStep.Turn(SHIELD, HandTurn.rest(0, 0.36f, new Random(1)), false, 1, 90, 1);
            assertArrayEquals(new int[]{0, 0}, step.frame(turn, 2, 0, user, 0, PER_COUNT, 0f, 1 / 60.0),
                    "moved " + user);
        }
    }

    @Test
    void aPromptTurnLandsInTheTicksItsPlannerCounts() {
        // Block Clutch's defaults, and the turns whose planned tick the hand's slower start missed
        MouseSim.Profile p = new MouseSim.Profile(2400, 300, 30, 0.05f, 0f, 0f, 1e9f).promptly();
        double[][] turns = {{20, 6}, {30, 10}, {45, 6}, {60, 3}, {60, 10}, {75, 6}, {90, 3}, {90, 6}, {120, 10}};
        for (double[] turn : turns) {
            int planned = BridgeMath.turnTicks(turn[0], turn[1], p.ease(), p.minSpeed(), p.maxSpeed());
            for (double fps : RATES) {
                for (int seed = 0; seed < 50; seed++) {
                    double took = seconds(p, turn[0], turn[1], fps, seed, 0, 0);
                    assertTrue(took <= planned * 0.05 + 1e-9, turn[0] + " to " + turn[1] + " at " + fps + " fps, seed "
                            + seed + ": " + took + " s for " + planned + " ticks");
                }
            }
        }
    }

    @Test
    void hitFlicksReturnSettlesWithinOneTick() {
        for (double angle : new double[]{20, 90, 179}) {
            for (double fps : RATES) {
                int frames = (int) (0.05 * fps + 1e-9);
                double left = errorAfter(HitFlick.RETURN_TURN, angle, fps, frames);
                assertTrue(left <= PER_COUNT / 2, angle + " degrees at " + fps + " fps: " + left + " still open");
            }
        }
    }

    @Test
    void hitFlicksReturnSettlesWithinOneTickInARecordedStyleToo() {
        try {
            CameraStyle.load(CameraStyleTest.style(120, 0.5, 1, 4, 5).toJson());
            MouseSim.Profile p = CameraStyle.shaped(HitFlick.RETURN_TURN, true);
            for (double fps : RATES) {
                double left = errorAfter(p, 90, fps, (int) (0.05 * fps + 1e-9));
                assertTrue(left <= PER_COUNT / 2, "at " + fps + " fps: " + left + " still open");
            }
        } finally {
            CameraStyle.forget();
        }
    }

    @Test
    void theCatchUpClosesOnTheViewWhileTheMouseMoves() {
        for (double fps : RATES) {
            double still = catchUp(fps, 0, 0);
            assertTrue(still < 0.35, "still at " + fps + " fps: " + still);
            for (double speed : new double[]{60, 300}) {
                for (double[] way : new double[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    double took = catchUp(fps, way[0] * speed, way[1] * speed);
                    assertTrue(took <= still + 1 / fps, "hand " + way[0] * speed + "," + way[1] * speed + " at " + fps
                            + " fps: " + took + " s against " + still + " s");
                }
            }
        }
    }

    /**
     * Seconds a held view's catch-up takes over a 60 degree gap while the player's mouse moves at a steady speed, as
     * the mouse handler and {@link HeldView} run it: the movement turns the player and the view alike, and the turn's
     * speeds are set again each frame.
     */
    private static double catchUp(double fps, double handYaw, double handPitch) {
        double dt = 1 / fps, base = HeldViewSync.BASE_MIN, t = 0;
        HandTurn hand = HandTurn.rest(0.05, 0.36f, new Random(1));
        TurnStep step = new TurnStep();
        double playerYaw = 0, playerPitch = 0, viewYaw = 60, viewPitch = 0;
        double userYaw = handYaw * dt, userPitch = handPitch * dt;
        while (t < 2) {
            double gapYaw = viewYaw - playerYaw, gapPitch = viewPitch - playerPitch;
            if (MouseCounts.arrived(gapYaw, gapPitch, PER_COUNT, 0f)) return t;
            t += dt;
            double manual = HeldViewSync.manualSpeed(userYaw, userPitch, 1, dt);
            float top = (float) HeldViewSync.topSpeed(Math.hypot(gapYaw, gapPitch), base, manual, dt);
            MouseSim.Profile p = new MouseSim.Profile(900, 25, 30, 0.05f, 0f, 0f, 1e9f)
                    .withSpeeds(top, (float) Math.min(base, top));
            double[] pending = MouseSim.pendingHand(userYaw, userPitch, false, true);
            int[] own = step.frame(new TurnStep.Turn(p, hand, false, t, 60, 1), gapYaw, gapPitch,
                    pending[0], pending[1], PER_COUNT, 0f, dt);
            viewYaw += userYaw;
            viewPitch += userPitch;
            playerYaw += userYaw + own[0] * PER_COUNT;
            playerPitch += userPitch + own[1] * PER_COUNT;
        }
        return t;
    }

    @Test
    void aTurnAlwaysArrivesHoweverFarTheYawHasWoundUp() {
        // the game adds each count to a float yaw it never wraps, so the view isn't on an exact grid: a turn could
        // find half a count and a hair left on both sides of its target and rock between the two for good, and the
        // camera held for it never came back
        for (double sensitivity : new double[]{0, 0.05, 0.15, 0.25, 0.5, 0.7, 1}) {
            for (float wound : new float[]{0, 400, 1500, 6000, 25000}) {
                Random r = new Random(11);
                int stuck = 0;
                for (int i = 0; i < 1500; i++) if (!arrives(r, sensitivity, wound)) stuck++;
                assertEquals(0, stuck, "turns that never arrived at sensitivity " + sensitivity + ", yaw " + wound);
            }
        }
    }

    /** One held turn as the game applies it (MC Entity.turn, in floats): whether it is over within four seconds. */
    private static boolean arrives(Random r, double sensitivity, float wound) {
        double per = MouseCounts.degreesPerCount(sensitivity, false);
        float yaw = (r.nextFloat() * 2 - 1) * (wound + 180), pitch = r.nextFloat() * 120 - 60;
        float toYaw = r.nextFloat() * 360 - 180, toPitch = r.nextFloat() * 160 - 80;
        double start = Math.hypot(Mth.wrapDegrees(toYaw - yaw), toPitch - pitch), dt = 1 / 144.0;
        MouseSim.Profile p = new MouseSim.Profile(1400, 120, 14, 0.15f, 0f, 0f, 1e9f);
        HandTurn hand = HandTurn.rest(p.curve(), p.curvePeak(), r);
        TurnStep step = new TurnStep();
        for (int i = 1; i <= 576; i++) {
            double left = Mth.wrapDegrees(toYaw - yaw), up = toPitch - pitch;
            if (MouseCounts.arrived(left, up, per, yaw)) return true;
            hand.advance(dt, r);
            int[] own = step.frame(new TurnStep.Turn(p, hand, false, i * dt, start, 1), left, up, 0, 0, per, yaw, dt);
            yaw += (float) (own[0] * per / 0.15F) * 0.15F;
            pitch = Math.clamp(pitch + (float) (own[1] * per / 0.15F) * 0.15F, -90f, 90f);
        }
        return false;
    }

    /** The larger axis error left after {@code frames} frames of a turn nobody else moves. */
    private static double errorAfter(MouseSim.Profile p, double angle, double fps, int frames) {
        HandTurn hand = HandTurn.rest(p.curve(), p.curvePeak(), new Random(3));
        TurnStep step = new TurnStep();
        double yaw = angle, pitch = 0;
        for (int i = 1; i <= frames && !MouseCounts.arrived(yaw, pitch, PER_COUNT, 0f); i++) {
            int[] own = step.frame(new TurnStep.Turn(p, hand, false, i / fps, angle, 1), yaw, pitch, 0, 0, PER_COUNT,
                    0f, 1 / fps);
            yaw -= own[0] * PER_COUNT;
            pitch -= own[1] * PER_COUNT;
        }
        return Math.max(Math.abs(yaw), Math.abs(pitch));
    }

    /** Seconds a turn of {@code angle} takes to come within {@code tol}, the player pushing at a steady speed. */
    private static double seconds(MouseSim.Profile p, double angle, double tol, double fps, int seed,
                                  double pushYaw, double pushPitch) {
        Random noise = new Random(seed + 100);
        HandTurn hand = HandTurn.rest(p.curve(), p.curvePeak(), new Random(seed));
        TurnStep step = new TurnStep();
        double dt = 1 / fps, yaw = angle, pitch = 0, t = 0;
        while (Math.hypot(yaw, pitch) > tol && t < 3) {
            t += dt;
            hand.advance(dt, noise);
            int[] own = step.frame(new TurnStep.Turn(p, hand, false, t, angle, 1), yaw, pitch, pushYaw * dt,
                    pushPitch * dt, PER_COUNT, 0f, dt);
            yaw -= pushYaw * dt + own[0] * PER_COUNT;
            pitch -= pushPitch * dt + own[1] * PER_COUNT;
        }
        return t;
    }

    @Test
    void aFlowingTurnLandsNoLaterThanOneFromRest() {
        MouseSim.Profile p = new MouseSim.Profile(1800, 200, 30, 0f, 0f, 0f, 1e9f);
        for (double fps : RATES) {
            for (double from : new double[]{0, 200, -200}) { // already moving its way, or the other way
                double rest = landing(p, fps, null), flow = landing(p, fps, moving(from));
                assertTrue(flow <= rest + (from < 0 ? 0.03 : 0.012),
                        fps + " fps from " + from + ": " + flow + " s against " + rest);
            }
        }
    }

    @Test
    void aFlowingTurnSpeedsUpEvenlyInsteadOfAtOnce() {
        double[][] speeds = {{1800, 200}, {610, 320}};
        for (double[] v : speeds) {
            MouseSim.Profile p = new MouseSim.Profile((float) v[0], (float) v[1], 30, 0f, 0f, 0f, 1e9f).flowing();
            for (double fps : new double[]{144, 240}) {
                List<Double> shape = speeds(p, 45, fps, new HandGlide());
                double peak = Collections.max(shape);
                double early = shape.get((int) (shape.size() * 0.2)) / peak;
                double at = shape.indexOf(peak) / (double) shape.size();
                assertTrue(early < 0.65, v[0] + " at " + fps + " fps: a fifth in at " + early + " of its top speed");
                assertTrue(at > 0.25 && at < 0.65, v[0] + " at " + fps + " fps: fastest at " + at + " of the turn");
            }
        }
    }

    @Test
    void aTurnTheHandIsAlreadyMakingDoesNotSpeedUpFromRestAgain() {
        MouseSim.Profile p = new MouseSim.Profile(610, 320, 30, 0f, 0f, 0f, 1e9f).flowing();
        List<Double> shape = speeds(p, 45, 240, moving(550));
        assertTrue(shape.get(1) > 500, "it keeps its speed: " + shape.get(1));
    }

    @Test
    void aFlowingTurnGoesAsFastAsItIsWide() {
        var p = new MouseSim.Profile(610, 320, 30, 0, 0, 0, 1e9f).flowing();
        double small = speeds(p, 25, 1000, new HandGlide()).stream().mapToDouble(v -> v).max().orElse(0);
        double wide = speeds(p, 90, 1000, new HandGlide()).stream().mapToDouble(v -> v).max().orElse(0);
        assertTrue(wide > 1.8 * small, "90 degrees at " + wide + ", 25 degrees at " + small);
        var other = new MouseSim.Profile(610, 320, 30, 0, 0, 0, 1e9f); // other modules keep the speed they were set to
        assertTrue(speeds(other, 90, 1000, null).stream().mapToDouble(v -> v).max().orElse(0) < 800);
    }

    @Test
    void aSmallFlowingTurnIsNotHeldBack() {
        MouseSim.Profile p = new MouseSim.Profile(1800, 200, 30, 0f, 0f, 0f, 1e9f).flowing();
        List<Double> shape = speeds(p, 6, 240, new HandGlide());
        assertTrue(shape.size() / 240.0 < 0.07, "six degrees took " + shape.size() / 240.0 + " s");
    }

    /** The speed of every frame of a turn of {@code angle} degrees until less than one is left, degrees a second. */
    private static List<Double> speeds(MouseSim.Profile p, double angle, double fps, HandGlide glide) {
        HandTurn hand = HandTurn.rest(0, 0.36f, new Random(4));
        TurnStep step = new TurnStep();
        double left = angle, dt = 1 / fps, elapsed = MouseSim.FLOW_START;
        List<Double> out = new ArrayList<>();
        while (Math.abs(left) > 1 && out.size() < fps) {
            elapsed += dt;
            var turn = new TurnStep.Turn(p, hand, false, elapsed, angle, 1, glide);
            double moved = step.frame(turn, left, 0, 0, 0, 0.01, 0f, dt)[0] * 0.01;
            left -= moved;
            out.add(moved / dt);
        }
        return out;
    }

    private static HandGlide moving(double speed) {
        HandGlide g = new HandGlide();
        for (int i = 0; i < 100; i++) g.chase(speed, 0, 0.005);
        return g;
    }

    /** Seconds until a 30 degree turn is within 4. */
    private static double landing(MouseSim.Profile p, double fps, HandGlide glide) {
        HandTurn hand = HandTurn.rest(0, 0.36f, new Random(4));
        TurnStep step = new TurnStep();
        double yaw = 30, dt = 1 / fps, elapsed = glide == null ? 0 : MouseSim.FLOW_START, t = 0;
        while (Math.abs(yaw) > 4 && t < 1) {
            elapsed += dt;
            t += dt;
            var turn = new TurnStep.Turn(p, hand, false, elapsed, 30, 1, glide);
            yaw -= step.frame(turn, yaw, 0, 0, 0, 0.01, 0f, dt)[0] * 0.01;
        }
        return t;
    }
}
