package dev.erebus.client.input;

import dev.erebus.client.module.combat.crystal.TurnModel;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the hand layer's bounds, its ease-in, its counter-bend, and that a hand-shaped turn still arrives. */
class HandTurnTest {

    @Test
    void aTurnFromRestStartsSlowAndNeverPassesTheSpeedLimit() {
        for (int seed = 0; seed < 40; seed++) {
            HandTurn h = HandTurn.rest(0.18, 0.36f, new Random(seed));
            assertEquals(0, h.speed(0), 1e-12);
            assertTrue(h.speed(0.008) < 0.45, "first frames are slow: " + h.speed(0.008));
            assertTrue(h.speed(0.12) > 0.6, "up to speed later: " + h.speed(0.12));
            for (double t = 0; t <= 0.6; t += 0.002) {
                double s = h.speed(t);
                assertTrue(s >= 0 && s <= 1, "speed " + s + " at " + t);
            }
        }
    }

    @Test
    void everyTurnDrawsItsOwnBrakingAndPace() {
        double minEase = 99, maxEase = 0, minSpeed = 99, maxSpeed = 0;
        for (int seed = 0; seed < 200; seed++) {
            HandTurn h = HandTurn.rest(0.18, 0.36f, new Random(seed));
            double e = h.ease(30) / 30;
            assertTrue(e >= HandTurn.MIN_EASE - 1e-9 && e <= HandTurn.MAX_EASE + 1e-9, "ease " + e);
            double s = h.speed(0.15);
            minEase = Math.min(minEase, e);
            maxEase = Math.max(maxEase, e);
            minSpeed = Math.min(minSpeed, s);
            maxSpeed = Math.max(maxSpeed, s);
        }
        assertTrue(maxEase - minEase > 0.08, "braking varies: " + minEase + ".." + maxEase);
        assertTrue(maxSpeed - minSpeed > 0.02, "pace varies: " + minSpeed + ".." + maxSpeed);
    }

    @Test
    void aZeroCurveStaysStraight() {
        HandTurn h = HandTurn.rest(0, 0.36f, new Random(3));
        for (double p = 0; p <= 1; p += 0.05) assertEquals(0, h.bend(p, p * 0.3), 0);
    }

    @Test
    void theBowIsZeroAtBothEndsAndBounded() {
        for (float peak : new float[]{0.25f, 0.3f, 0.36f}) {
            for (int seed = 0; seed < 30; seed++) {
                HandTurn h = HandTurn.rest(0.3, peak, new Random(seed));
                assertEquals(0, h.bend(0, 0.01), 0);
                assertEquals(0, h.bend(1, 0.2), 0);
                for (double p = 0; p <= 1; p += 0.01) {
                    double b = h.bend(p, p * 0.2);
                    assertTrue(Math.abs(b) <= HandTurn.MAX_BEND + 1e-12, "bend " + b);
                }
            }
        }
    }

    @Test
    void theHandBowsOutAndThenCorrectsTheOtherWay() {
        for (int seed = 0; seed < 100; seed++) {
            for (float peak : new float[]{0.3f, 0.36f}) {
                HandTurn h = HandTurn.rest(0.18, peak, new Random(seed));
                double main = h.bend(0.36, 0.05);
                assertTrue(main != 0, "main bow at its peak");
                boolean turned = false;
                for (double p = 0.7; p <= 0.86; p += 0.01) {
                    if (main * h.bend(p, 0.15) < 0) turned = true;
                }
                assertTrue(turned, "late counter-bend turns the other way, seed " + seed);
            }
        }
    }

    @Test
    void mostHandShapedTurnsCrossTheStraightLine() {
        int crossed = 0;
        for (int seed = 0; seed < 24; seed++) {
            HandTurn h = HandTurn.rest(0.18, 0.36f, new Random(seed));
            if (turn(60, 1800, 200, 30, 0.18, 60, h).crossed()) crossed++;
        }
        assertTrue(crossed >= 9, "turns crossing the line: " + crossed + "/24");
    }

    @Test
    void aHandShapedTurnEasesInAndNeverTakesMuchLonger() {
        double[][] profiles = {{1800, 200, 30}, {1500, 150, 26}}; // Crystal Aura and Anchor Sequence defaults
        double[] angles = {5, 15, 30, 60, 120, 180};
        double[] rates = {30, 60, 144, 240};
        for (double[] p : profiles) {
            for (double fps : rates) {
                for (double angle : angles) {
                    Turn bare = turn(angle, p[0], p[1], p[2], 0.18, fps, null);
                    for (int seed = 0; seed < 6; seed++) {
                        HandTurn h = HandTurn.rest(0.18, 0.36f, new Random(seed));
                        Turn hand = turn(angle, p[0], p[1], p[2], 0.18, fps, h);
                        String where = "angle=" + angle + " fps=" + fps + " seed=" + seed;
                        assertTrue(hand.ms() <= bare.ms() + 120, where + ": " + hand.ms() + " vs " + bare.ms());
                        if (angle >= 30) {
                            assertTrue(hand.bow() > 0.003 && hand.bow() < 0.15, where + ": bow " + hand.bow());
                        }
                        if (fps >= 60 && angle >= 30) {
                            assertTrue(hand.firstSpeed() < 0.65 * bare.firstSpeed(),
                                    where + ": first " + hand.firstSpeed() + " vs " + bare.firstSpeed());
                        }
                    }
                }
            }
        }
    }

    @Test
    void aHandShapedTurnReachesFourDegreesWithinTwoTicksOfTheModel() {
        double[][] profiles = {{1800, 200, 30}, {1500, 150, 26}}; // Crystal Aura and Anchor Sequence defaults
        double[] angles = {8, 12, 20, 30, 45, 60, 90, 120, 180};
        double[] rates = {30, 60, 144, 240};
        for (double[] p : profiles) {
            for (double fps : rates) {
                for (double angle : angles) {
                    int budget = TurnModel.ticks(angle, 4, p[0], p[1], p[2], 1) + 2;
                    for (int seed = 0; seed < 6; seed++) {
                        HandTurn h = HandTurn.rest(0.18, 0.36f, new Random(seed));
                        double seconds = secondsToTolerance(angle, p[0], p[1], p[2], 0.18, fps, h, 4);
                        int ticks = (int) Math.ceil(seconds * 20 - 1e-9);
                        assertTrue(ticks <= budget, "angle=" + angle + " fps=" + fps + " seed=" + seed
                                + ": " + ticks + " ticks vs budget " + budget);
                    }
                }
            }
        }
    }

    @Test
    void perFrameNoiseChangesPaceAndPathButStaysBounded() {
        double maxSpeedDiff = 0, maxBendDiff = 0, dt = 1 / 60.0;
        for (int seed = 0; seed < 40; seed++) {
            HandTurn noisy = HandTurn.rest(0.3, 0.36f, new Random(seed));
            HandTurn quiet = HandTurn.rest(0.3, 0.36f, new Random(seed));
            HandTurn straight = HandTurn.rest(0, 0.36f, new Random(seed));
            Random noise = new Random(seed + 500);
            for (int i = 1; i <= 120; i++) {
                double t = i * dt;
                noisy.advance(dt, noise);
                straight.advance(dt, noise);
                double s = noisy.speed(t);
                assertTrue(s >= 0 && s <= 1, "speed " + s + " at " + t);
                maxSpeedDiff = Math.max(maxSpeedDiff, Math.abs(s - quiet.speed(t)));
                for (double p = 0.1; p <= 0.9; p += 0.1) {
                    double b = noisy.bend(p, t);
                    assertTrue(Math.abs(b) <= HandTurn.MAX_BEND + 1e-12, "bend " + b);
                    maxBendDiff = Math.max(maxBendDiff, Math.abs(b - quiet.bend(p, t)));
                    assertEquals(0, straight.bend(p, t), 0);
                }
            }
        }
        assertTrue(maxSpeedDiff > 0.02, "per-frame noise varies the pace: " + maxSpeedDiff);
        assertTrue(maxBendDiff > 0.003, "per-frame noise roughens the path: " + maxBendDiff);
    }

    @Test
    void noisyTurnsStillArriveWithinTwoTicksOfTheModel() {
        double[][] profiles = {{1800, 200, 30}, {900, 600, 16}, {600, 600, 16}}; // Crystal Aura and fast Fireball Deflect
        double[] angles = {4, 8, 15, 45, 90};
        double[] rates = {30, 60, 144, 240};
        for (double[] p : profiles) {
            for (double fps : rates) {
                for (double angle : angles) {
                    int budget = TurnModel.ticks(angle, 4, p[0], p[1], p[2], 1) + 2;
                    for (int seed = 0; seed < 6; seed++) {
                        HandTurn h = HandTurn.rest(0.3, 0.36f, new Random(seed + 700));
                        double seconds = secondsToTolerance(angle, p[0], p[1], p[2], 0.3, fps, h, 4,
                                new Random(seed + 900));
                        int ticks = (int) Math.ceil(seconds * 20 - 1e-9);
                        assertTrue(ticks <= budget, "max=" + p[0] + " min=" + p[1] + " angle=" + angle + " fps=" + fps
                                + " seed=" + seed + ": " + ticks + " ticks vs budget " + budget);
                    }
                }
            }
        }
    }

    @Test
    void calmRemovesThePerFrameNoiseButKeepsTheDrawnShape() {
        for (int seed = 0; seed < 20; seed++) {
            HandTurn a = HandTurn.rest(0.3, 0.36f, new Random(seed));
            HandTurn b = HandTurn.rest(0.3, 0.36f, new Random(seed));
            HandTurn straight = HandTurn.rest(0, 0.36f, new Random(seed));
            a.advance(1 / 60.0, new Random(seed + 1000));
            b.advance(1 / 60.0, new Random(seed + 2000));
            straight.advance(1 / 60.0, new Random(seed + 3000));
            for (double t = 0.02; t <= 0.5; t += 1 / 60.0) {
                double calmA = a.speed(t, 0), calmB = b.speed(t, 0);
                assertEquals(calmA, calmB, 0, "noiseScale 0 ignores the pulse, seed " + seed);
                assertTrue(calmA >= 0 && calmA <= 1, "calm speed " + calmA);
                double noisyA = a.speed(t, 1), noisyB = b.speed(t, 1);
                assertTrue(noisyA >= 0 && noisyA <= 1 && noisyB >= 0 && noisyB <= 1, "noisy speed in 0..1");
                for (double p = 0.1; p <= 0.9; p += 0.1) {
                    assertEquals(a.bend(p, t, 0), b.bend(p, t, 0), 0, "noiseScale 0 ignores sway and tremor");
                    assertEquals(0, straight.bend(p, t, 0), 0);
                    assertEquals(0, straight.bend(p, t, 1), 0);
                    assertTrue(Math.abs(a.bend(p, t, 0)) <= HandTurn.MAX_BEND + 1e-12);
                    assertTrue(Math.abs(a.bend(p, t, 1)) <= HandTurn.MAX_BEND + 1e-12);
                }
            }
            boolean differs = false;
            for (double t = 0.02; t <= 0.5 && !differs; t += 1 / 60.0) {
                if (Math.abs(a.speed(t, 1) - b.speed(t, 1)) > 1e-6) differs = true;
                for (double p = 0.1; p <= 0.9 && !differs; p += 0.1) {
                    if (Math.abs(a.bend(p, t, 1) - b.bend(p, t, 1)) > 1e-9) differs = true;
                }
            }
            assertTrue(differs, "noiseScale 1 keeps the per-frame noise, seed " + seed);
        }
    }

    @Test
    void everyTurnHasOneBriefHesitationInsideItsWindow() {
        for (int seed = 0; seed < 50; seed++) {
            HandTurn h = HandTurn.rest(0.3, 0.36f, new Random(seed));
            assertEquals(1, h.hesitation(-1), 0);
            assertEquals(1, h.hesitation(0), 0);
            assertEquals(1, h.hesitation(0.5), 0);
            double min = 1;
            for (double t = 0; t <= 0.5; t += 0.0005) {
                double v = h.hesitation(t);
                assertTrue(v <= 1 + 1e-12 && v >= 1 - HandTurn.MAX_HESITATION_DEPTH - 1e-12,
                        "hesitation " + v + " at " + t);
                min = Math.min(min, v);
            }
            assertTrue(min <= 1 - HandTurn.MIN_HESITATION_DEPTH + 1e-3,
                    "dips at least the minimum, seed " + seed + ": " + min);
        }
    }

    @Test
    void handShapedTurnsKeepTheModulesPace() {
        // the hand's speed layer must not make crystalling feel slower: at 60 fps a hand-shaped turn of 30 degrees or
        // more takes on average at most a fifth longer than the plain profile law (and no single seed much longer),
        // on both Crystal Aura and Anchor Sequence. One frame at 60 fps is a sixth of a 100 ms turn, so the per-seed
        // bound allows a frame or two of noise; the average is what a player feels as the pace.
        double[][] profiles = {{1800, 200, 30}, {1500, 150, 26}};
        double[] angles = {30, 60, 120};
        int seeds = 12;
        for (double[] p : profiles) {
            for (double angle : angles) {
                double bare = turn(angle, p[0], p[1], p[2], 0.18, 60, null).ms() / 1000;
                double sum = 0, worst = 0;
                for (int seed = 0; seed < seeds; seed++) {
                    HandTurn h = HandTurn.rest(0.18, 0.36f, new Random(seed));
                    double hand = secondsToTolerance(angle, p[0], p[1], p[2], 0.18, 60, h, 0.075, new Random(seed + 900));
                    double overhead = hand / bare - 1;
                    sum += overhead;
                    worst = Math.max(worst, overhead);
                }
                double avg = sum / seeds;
                String where = "angle=" + angle + " profile=" + p[0];
                assertTrue(avg <= 0.25, where + ": average " + (avg * 100) + "% slower than bare");
                assertTrue(worst <= 0.45, where + ": worst seed " + (worst * 100) + "% slower than bare");
            }
        }
    }

    @Test
    void aResumedHandTakesTheNewProfilesShape() {
        for (int seed = 0; seed < 30; seed++) {
            HandTurn old = HandTurn.rest(0.30, 0.36f, new Random(seed));
            old.advance(1 / 60.0, new Random(seed + 17));
            HandTurn straight = old.withShape(0, 0.36f);
            HandTurn narrow = old.withShape(0.06, 0.36f);
            for (double p = 0; p <= 1; p += 0.05) {
                double t = p * 0.3;
                assertEquals(0, straight.bend(p, t), 0, "a straight return stays straight, seed " + seed);
                double[] u = straight.warp(0.3, 0.4);
                assertEquals(0.3, u[0], 0);
                assertEquals(0.4, u[1], 0);
                assertTrue(Math.abs(narrow.bend(p, t)) <= 0.25,
                        "reshaped bend stays within the new curve, seed " + seed + ": " + narrow.bend(p, t));
            }
            assertEquals(old.ease(30), narrow.ease(30), 0, "other draws carry over");
        }
    }

    @Test
    void warpKeepsUnitLengthAndLeavesStraightTurnsAlone() {
        double moved = 0;
        for (int seed = 0; seed < 40; seed++) {
            HandTurn h = HandTurn.rest(0.3, 0.36f, new Random(seed));
            double[] w = h.warp(0.3, 0.4);
            assertEquals(1, Math.hypot(w[0], w[1]), 1e-9, "warp keeps the step length");
            double ux = 0.3 / 0.5, uy = 0.4 / 0.5;
            moved += Math.abs(w[0] - ux) + Math.abs(w[1] - uy);
            HandTurn straight = HandTurn.rest(0, 0.36f, new Random(seed));
            double[] s = straight.warp(0.3, 0.4);
            assertEquals(0.3, s[0], 0);
            assertEquals(0.4, s[1], 0);
        }
        assertTrue(moved > 1e-3, "the asymmetry tilts some diagonal turns: " + moved);
    }

    /** Seconds a hand-shaped turn takes to come within {@code tol} degrees, by the same step rule as {@link #turn}. */
    private static double secondsToTolerance(double angle, double maxSpeed, double minSpeed, double ease,
                                             double curve, double fps, HandTurn hand, double tol) {
        return secondsToTolerance(angle, maxSpeed, minSpeed, ease, curve, fps, hand, tol, null);
    }

    /** As above, with optional per-frame hand noise advanced before each frame's step. */
    private static double secondsToTolerance(double angle, double maxSpeed, double minSpeed, double ease,
                                             double curve, double fps, HandTurn hand, double tol, Random noise) {
        double dt = 1 / fps, x = 0, y = 0, t = 0;
        for (int i = 0; i < 6000; i++) {
            double dx = angle - x, dy = -y, dist = Math.hypot(dx, dy);
            if (dist <= tol) return t;
            t += dt;
            if (noise != null) hand.advance(dt, noise);
            double e = hand.ease(ease);
            double move = Math.max(dist * (1 - Math.exp(-e * dt)), minSpeed * dt);
            move = Math.min(Math.min(move, maxSpeed * dt), dist) * hand.speed(t);
            double ux = dx / dist, uy = dy / dist;
            double p = 1 - Math.min(1, dist / angle);
            double b = hand.bend(p, t);
            double vx = ux - uy * b, vy = uy + ux * b, vl = Math.hypot(vx, vy);
            x += vx / vl * move;
            y += vy / vl * move;
        }
        return t;
    }

    /** One simulated turn: frames, length in ms, first frame's speed, widest sideways share, and line crossing. */
    private record Turn(int frames, double ms, double firstSpeed, double bow, boolean crossed) {
    }

    /**
     * A turn simulated with MouseSim.frameDelta's step rule: {@code hand} null is the bare profile law, otherwise the
     * hand scales the step and, at the side it drew, bends the path. The target is {@code angle} degrees along one
     * axis; a turn has arrived when both axes are within half a default mouse count.
     */
    private static Turn turn(double angle, double maxSpeed, double minSpeed, double ease, double curve, double fps,
                             HandTurn hand) {
        double dt = 1 / fps, x = 0, y = 0, t = 0, bow = 0, far = 0, near = 0, first = 0;
        int frames = 0;
        for (int i = 0; i < 2000; i++) {
            double dx = angle - x, dy = -y, dist = Math.hypot(dx, dy);
            if (Math.abs(dx) <= 0.075 && Math.abs(dy) <= 0.075) break;
            t += dt;
            double e = hand == null ? ease : hand.ease(ease);
            double move = Math.max(dist * (1 - Math.exp(-e * dt)), minSpeed * dt);
            move = Math.min(Math.min(move, maxSpeed * dt), dist);
            if (hand != null) move *= hand.speed(t);
            if (frames == 0) first = move / dt;
            double ux = dx / dist, uy = dy / dist;
            double p = 1 - Math.min(1, dist / angle);
            double b = hand == null ? TurnShape.bend(p, curve, 1, 0.36) : hand.bend(p, t);
            double vx = ux - uy * b, vy = uy + ux * b, vl = Math.hypot(vx, vy);
            x += vx / vl * move;
            y += vy / vl * move;
            bow = Math.max(bow, Math.abs(y));
            far = Math.max(far, y);
            near = Math.min(near, y);
            frames++;
        }
        return new Turn(frames, t * 1000, first, bow / angle, far > angle * 0.001 && near < -angle * 0.001);
    }
}
