package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.combat.bow.Futures.Path;
import dev.erebus.client.module.combat.bow.InputGuess.Keys;
import dev.erebus.client.module.combat.crystal.FlightModel;
import dev.erebus.client.module.combat.crystal.FlightModel.Floor;
import dev.erebus.client.module.combat.crystal.FlightModel.State;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FuturesTest {
    private static final Floor FLAT = (x, y, z) -> 0;
    private static final State STAND = new State(0, 0, 0, 0, 0, 0, true);

    private static Keys strafe(int s) {
        return new Keys(0, s, false, false, false, false);
    }

    private static Path of(List<Path> paths, String kind) {
        return paths.stream().filter(p -> p.kind().equals(kind)).findFirst().orElseThrow();
    }

    private static List<Path> all(List<Path> paths, String prefix) {
        return paths.stream().filter(p -> p.kind().startsWith(prefix)).toList();
    }

    /** The tick after the {@code @} of a kind such as {@code stop@7}. */
    private static int tick(Path p) {
        return Integer.parseInt(p.kind().substring(p.kind().indexOf('@') + 1));
    }

    /** Ticks at which the x move changes sign, a move counting from {@code t} to {@code t + 1}. */
    private static List<Integer> xTurns(Path p) {
        List<Integer> turns = new ArrayList<>();
        double last = 0;
        for (int t = 0; t + 1 < p.x().length; t++) {
            double dx = p.x()[t + 1] - p.x()[t];
            if (Math.abs(dx) < 1e-6) continue;
            if (last != 0 && Math.signum(dx) != Math.signum(last)) turns.add(t);
            last = dx;
        }
        return turns;
    }

    /** A/D every 6 ticks for 72 ticks, then {@code a} more ticks of A. */
    private static Habits rhythm(int a) {
        Habits h = new Habits(1);
        for (int i = 0; i < 72 + a; i++) h.add(strafe((i / 6) % 2 == 0 ? 1 : -1), true);
        return h;
    }

    /** A for 10 ticks then nothing for 8, {@code reps} times. */
    private static Habits stopGo(int reps) {
        Habits h = new Habits(1);
        for (int n = 0; n < reps; n++) {
            for (int i = 0; i < 10; i++) h.add(strafe(1), true);
            for (int i = 0; i < 8; i++) h.add(strafe(0), true);
        }
        return h;
    }

    /** A for exactly 15 ticks then nothing for exactly 10, six times, then {@code walk} ticks of A. */
    private static Habits walk15Stand10(int walk) {
        Habits h = new Habits(1);
        for (int n = 0; n < 6; n++) {
            for (int i = 0; i < 15; i++) h.add(strafe(1), true);
            for (int i = 0; i < 10; i++) h.add(strafe(0), true);
        }
        for (int i = 0; i < walk; i++) h.add(strafe(1), true);
        return h;
    }

    private static Path heaviest(List<Path> paths) {
        return paths.stream().max((a, b) -> Double.compare(a.weight(), b.weight())).orElseThrow();
    }

    @Test
    void newTargetKeepsCurrentMotionMostLikely() {
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(new Keys(1, 0, false, true, false, false), true);
        List<Path> paths = Futures.roll(STAND, 0, h, FLAT, 12);
        Path keep = of(paths, "keep");
        for (Path p : paths) assertTrue(keep.weight() >= p.weight(), p.kind());
    }

    @Test
    void rhythmicStrafeerSwitchesInPath() {
        Habits h = new Habits(1);
        for (int i = 0; i < 77; i++) h.add(strafe((i / 6) % 2 == 0 ? 1 : -1), true);
        assertEquals(5, h.heldFor());
        assertEquals(1, h.current().strafe());
        List<Path> paths = Futures.roll(STAND, 0, h, FLAT, 12);
        Path keep = of(paths, "keep");
        Path sw = paths.stream().filter(p -> p.kind().startsWith("switch@")).max(
                (a, b) -> Double.compare(a.weight(), b.weight())).orElseThrow();
        assertTrue(sw.weight() > keep.weight());
        // yaw 0: A pushes +x, so keep ends right of the start and the switch left of it
        assertTrue(keep.x()[12] > 0.5);
        assertTrue(sw.x()[12] < 0);
    }

    @Test
    void wallStopsPath() {
        Floor wall = new Floor() {
            @Override
            public double below(double x, double y, double z) {
                return 0;
            }

            @Override
            public double[] slide(double x, double y, double z, double dx, double dz) {
                return new double[]{Math.min(dx, 1.7 - x), dz};
            }
        };
        Habits h = new Habits(1);
        for (int i = 0; i < 30; i++) h.add(new Keys(0, 1, false, true, false, false), true);
        List<Path> paths = Futures.roll(STAND, 0, h, wall, 30);
        for (Path p : paths) {
            for (double x : p.x()) assertTrue(x <= 1.7 + 1e-9, p.kind());
        }
        double max = 0;
        for (double x : of(paths, "keep").x()) max = Math.max(max, x);
        assertTrue(max > 1.6, "keep reaches the wall: " + max);
    }

    @Test
    void jumpPathRisesAndSprintTravelsFurther() {
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(new Keys(1, 0, false, true, false, false), true);
        List<Path> paths = Futures.roll(STAND, 0, h, FLAT, 12);
        Path jump = of(paths, "jump"), keep = of(paths, "keep");
        assertNotNull(jump, "jump path");
        double peak = 0;
        for (int t = 0; t <= 12; t++) peak = Math.max(peak, jump.y()[t]);
        assertEquals(1.25, peak, 0.1);
        // yaw 0 faces +z; the sprint jump adds 0.2 along it
        assertTrue(jump.z()[12] > keep.z()[12]);

        Floor none = (x, y, z) -> Double.NEGATIVE_INFINITY;
        State air = new State(0, 60, 0, 0, 0, 0, false);
        List<Path> airPaths = Futures.roll(air, 0, h, none, 10);
        assertFalse(airPaths.isEmpty());
        for (Path p : airPaths) assertTrue(!p.kind().equals("jump"));
    }

    @Test
    void stopPathLosesSpeed() {
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(strafe(1), true);
        int ticks = 12;
        List<Path> paths = Futures.roll(STAND, 0, h, FLAT, ticks);
        Path stop = all(paths, "stop@").get(0), keep = of(paths, "keep");
        assertNotNull(stop, "stop path");
        assertEquals(ticks + 1, stop.x().length);
        double stopMove = stop.x()[ticks] - stop.x()[ticks - 1];
        double keepMove = keep.x()[ticks] - keep.x()[ticks - 1];
        assertTrue(stopMove < keepMove);
    }

    @Test
    void stopPathKeepsGoingFirst() {
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(strafe(1), true);
        State walking = new State(0, 0, 0, 0.1, 0, 0, true);
        List<Path> paths = Futures.roll(walking, 0, h, FLAT, 14);
        Path keep = of(paths, "keep");
        assertFalse(all(paths, "stop@").isEmpty());
        for (Path stop : all(paths, "stop@")) {
            assertTrue(tick(stop) > 0, stop.kind());
            assertEquals(keep.x()[tick(stop)], stop.x()[tick(stop)], 1e-9, stop.kind());
        }
    }

    @Test
    void pathsFallWithNoFloor() {
        Floor none = (x, y, z) -> Double.NEGATIVE_INFINITY;
        State air = new State(0, 60, 0, 0.1, 0, 0, false);
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(strafe(1), false);
        List<Path> paths = Futures.roll(air, 0, h, none, 10);
        assertTrue(!paths.isEmpty());
        for (Path p : paths) {
            for (int t = 3; t < p.y().length; t++) assertTrue(p.y()[t] < p.y()[t - 1], p.kind() + " " + t);
        }
    }

    @Test
    void weightsSumToOne() {
        Habits h = new Habits(1);
        for (int i = 0; i < 40; i++) h.add(strafe((i / 6) % 2 == 0 ? 1 : -1), true);
        for (Habits habits : new Habits[]{new Habits(1), h}) {
            List<Path> paths = Futures.roll(STAND, 30f, habits, FLAT, 15);
            assertTrue(paths.size() <= 11);
            double sum = 0;
            for (Path p : paths) {
                sum += p.weight();
                assertEquals(16, p.x().length);
            }
            assertEquals(1, sum, 1e-9);
        }
    }

    @Test
    void longHolderKeepsCourse() {
        Habits h = new Habits(1);
        for (int i = 0; i < 40; i++) h.add(strafe(1), true);
        State walking = new State(0, 0, 0, 0.1, 0, 0, true);
        List<Path> paths = Futures.roll(walking, 0, h, FLAT, 30);
        // the first bucket is ticks 0..4 with a near-flat hazard, so its mean tick is 1.96 -> switch@2; only 0 is wrong
        for (Path p : paths) assertFalse(p.kind().equals("switch@0"), p.kind());
        Path keep = of(paths, "keep");
        for (Path p : paths) {
            if (p.kind().startsWith("switch@")) assertTrue(keep.weight() >= p.weight(), p.kind());
        }
    }

    @Test
    void switchTicksAreBucketMeans() {
        Habits h = new Habits(1);
        for (int i = 0; i < 77; i++) h.add(strafe((i / 6) % 2 == 0 ? 1 : -1), true);
        // from 12 ticks every bucket spans at least two ticks, so its first tick and its mean tick differ
        for (int ticks = 12; ticks <= 30; ticks++) {
            for (Path p : Futures.roll(STAND, 0, h, FLAT, ticks)) {
                if (p.kind().startsWith("switch@")) {
                    assertTrue(Integer.parseInt(p.kind().substring(7)) > 0, p.kind() + " at horizon " + ticks);
                }
            }
        }
    }

    @Test
    void strafeReversesAgainAtTheLearnedHold() {
        Habits h = rhythm(2);
        assertEquals(2, h.heldFor());
        List<Path> paths = Futures.roll(STAND, 0, h, FLAT, 20);
        boolean chained = false;
        for (Path p : all(paths, "switch@")) {
            List<Integer> turns = xTurns(p);
            if (turns.size() < 2 || turns.get(0) < tick(p) || turns.get(0) > tick(p) + 2) continue;
            int gap = turns.get(1) - turns.get(0);
            if (gap >= 4 && gap <= 8) chained = true;
        }
        assertTrue(chained, "no switch path reverses again about 6 ticks after its first reversal");
    }

    @Test
    void fineSwitchBuckets() {
        List<Path> sw = all(Futures.roll(STAND, 0, rhythm(2), FLAT, 30), "switch@");
        assertEquals(6, sw.size());
        for (int i = 1; i < sw.size(); i++) assertTrue(tick(sw.get(i)) > tick(sw.get(i - 1)), sw.toString());
    }

    @Test
    void stopSplitsIntoBuckets() {
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(strafe(1), true);
        int ticks = 24;
        List<Path> stops = all(Futures.roll(STAND, 0, h, FLAT, ticks), "stop@");
        assertEquals(3, stops.size());
        for (int i = 1; i < stops.size(); i++) assertTrue(tick(stops.get(i)) > tick(stops.get(i - 1)));
        double keepShare = 1;
        for (int k = 0; k < ticks; k++) keepShare *= 1 - h.switchChance(h.heldFor() + k);
        double sum = 0;
        for (Path p : stops) sum += p.weight();
        // the raw masses already add to 1 (the switch paths carry 1 - keepShare), so normalising leaves them as is;
        // with no walk ended yet the stop hazard is the prior 1/(50 + 5 + k), whose survival over 24 ticks
        // telescopes to 54/78
        assertEquals(keepShare * (1 - 54.0 / 78), sum, 1e-9);
    }

    @Test
    void standingStopGoTargetMayStart() {
        Habits h = stopGo(5);
        for (int i = 0; i < 10; i++) h.add(strafe(1), true);
        for (int i = 0; i < 3; i++) h.add(strafe(0), true);
        int ticks = 16;
        List<Path> starts = all(Futures.roll(STAND, 0, h, FLAT, ticks), "start@");
        assertFalse(starts.isEmpty());
        double sum = 0;
        for (Path p : starts) {
            int k = tick(p);
            assertTrue(k < ticks, p.kind());
            // standing still until the start tick, then A at yaw 0 walks towards +x
            assertEquals(0, p.x()[k], 1e-9, p.kind());
            assertTrue(p.x()[ticks] > p.x()[k], p.kind());
            sum += p.weight();
        }
        assertTrue(sum > 0.3, "start weight " + sum);
    }

    @Test
    void neverMovedTargetHasNoStartPath() {
        Habits h = new Habits(1);
        for (int i = 0; i < 20; i++) h.add(strafe(0), true);
        for (Habits habits : new Habits[]{new Habits(1), h}) {
            assertTrue(all(Futures.roll(STAND, 0, habits, FLAT, 16), "start@").isEmpty());
        }
    }

    @Test
    void standStillKeepsWeightOnLongHorizons() {
        // trust 0 answers every rate with its prior: start 1/(20 + stood), jump 0.03; one step makes the target a mover
        Habits h = new Habits(0);
        h.add(strafe(1), true);
        h.add(strafe(0), true);
        int ticks = 30;
        List<Path> paths = Futures.roll(STAND, 0, h, FLAT, ticks);
        double keep = of(paths, "keep").weight();
        double start = 0;
        for (Path p : all(paths, "start@")) start += p.weight();
        // a standing target has no switch paths, so everything is a share of keepShare, which cancels: the stand-still
        // story is "no start in 30 ticks" (stood 1, so the product of (20 + k)/(21 + k) over k = 1..30, which
        // telescopes to 20/50) and then "no jump either" (0.97^30), so keep = 0.4 * 0.97^30 (about 0.16, never the 0
        // that carving both out of keep gave) and start/keep = (1 - 0.4) / 0.4 divided by the jump factor 0.97^30
        double noStart = 20.0 / 50, noJump = Math.pow(0.97, ticks);
        assertEquals(noStart * noJump, keep, 1e-9);
        assertTrue(keep > 0.05, "keep " + keep);
        assertEquals((1 - noStart) / noStart / noJump, start / keep, 1e-9);
    }

    @Test
    void startPathSneaksAsItWalkedBefore() {
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(new Keys(0, 1, false, false, true, false), true);
        for (int i = 0; i < 3; i++) h.add(strafe(0), true);
        List<Path> paths = Futures.roll(STAND, 0, h, FLAT, 16);
        assertFalse(all(paths, "start@").isEmpty());
        for (Path p : all(paths, "start@")) assertTrue(p.sneaking(), p.kind());
        assertFalse(of(paths, "keep").sneaking());
    }

    @Test
    void liveHorizonStrafer() {
        // a 10-tick horizon is the live case at 15 blocks: one-tick first bucket, so switch@0 can appear
        Habits h = rhythm(2);
        int ticks = 10;
        List<Path> paths = Futures.roll(STAND, 0, h, FLAT, ticks);
        List<Path> sw = all(paths, "switch@");
        assertEquals(6, sw.size());
        for (int i = 1; i < sw.size(); i++) assertTrue(tick(sw.get(i)) > tick(sw.get(i - 1)), sw.toString());
        assertEquals(3, all(paths, "stop@").size());
        double sum = 0;
        for (Path p : paths) sum += p.weight();
        assertEquals(1, sum, 1e-9);
        // the raw masses add to 1, so a weight is its raw mass: switch@0 holds only the chance of reversing next tick
        for (Path p : sw) {
            if (tick(p) == 0) assertEquals(h.switchChance(h.heldFor()), p.weight(), 1e-9);
        }
        // held 2 of a 6-tick rhythm: the likeliest reversal is 4 ticks out
        Path top = sw.stream().max((a, b) -> Double.compare(a.weight(), b.weight())).orElseThrow();
        assertEquals(4, tick(top), 1, top.kind());
    }

    /** The kinds and weights of {@code paths} match {@code expected}, given as kind, weight, kind, weight, ... */
    private static void assertWeights(List<Path> paths, Object... expected) {
        assertEquals(expected.length / 2, paths.size(), paths.toString());
        for (int i = 0; i < paths.size(); i++) {
            assertEquals(expected[2 * i], paths.get(i).kind());
            assertEquals((double) expected[2 * i + 1], paths.get(i).weight(), 1e-12, paths.get(i).kind());
        }
    }

    @Test
    void priorsOnlyWeights() {
        // The switch weights are 287ef47's, unchanged: the switch mass does not depend on stops or starts and the raw
        // masses add to 1. The stop, start, keep and jump weights are pinned since the stop and start priors fall
        // with the run (1/(50 + walked), 1/(20 + stood)); on 287ef47 they were a constant 0.02 / 0.05, which these
        // equal only at a run of 0, a length roll never asks about.
        Habits fresh = new Habits(1);
        fresh.add(strafe(1), true);
        List<Path> paths = Futures.roll(STAND, 0, fresh, FLAT, 20);
        assertWeights(paths,
                "switch@1", 0.23076923076923064, "switch@4", 0.14423076923076916, "switch@7", 0.125,
                "switch@11", 0.065217391304347810, "switch@14", 0.050167224080267550, "switch@17", 0.051282051282051280,
                "keep", 0.13457330664737732, "stop@2", 0.035714285714285726, "stop@9", 0.033068783068783070,
                "stop@16", 0.026455026455026454, "jump", 0.10352193144786084);
        // walked 1: no stop in 20 ticks is the product of (50 + k)/(51 + k) over k = 1..20, which telescopes to 50/70
        double keepShare = 1, stops = 0;
        for (int k = 0; k < 20; k++) keepShare *= 1 - fresh.switchChance(1 + k);
        for (Path p : all(paths, "stop@")) stops += p.weight();
        assertEquals(keepShare * (1 - 50.0 / 70), stops, 1e-12);
        // trust 0 answers every chance with its prior, here a standing target that has walked
        Habits stood = new Habits(0);
        for (int i = 0; i < 5; i++) stood.add(strafe(1), true);
        for (int i = 0; i < 3; i++) stood.add(strafe(0), true);
        assertWeights(Futures.roll(STAND, 0, stood, FLAT, 20),
                "keep", 0.28484465581877230, "start@2", 0.21428571428571427, "start@9", 0.15714285714285714,
                "start@16", 0.10476190476190475, "jump", 0.23896486799075160);
        Habits walks = new Habits(0);
        for (int i = 0; i < 5; i++) walks.add(strafe(1), true);
        assertWeights(Futures.roll(STAND, 0, walks, FLAT, 30),
                "switch@2", 0.26315789473684210, "switch@7", 0.15350877192982457, "switch@12", 0.10057471264367818,
                "switch@17", 0.070993914807302240, "switch@22", 0.052790346907993990,
                "switch@27", 0.040792540792540800, "keep", 0.082024173111100430, "stop@4", 0.049715909090909090,
                "stop@14", 0.036279176904176910, "stop@24", 0.027641277641277648, "jump", 0.12252128143435422);
    }

    @Test
    void stopMassIsTheHazardAtEachTicksWalk() {
        // a 3-tick horizon cuts the stop mass into one-tick buckets, so each stop@k carries exactly the chance of a
        // first stop at k: the hazard at a walk of 13 + k (13 walked, k more) after no stop before it. The spike of
        // the 15-tick walks sits at k = 2; an index one off moves it to 1 or out of the horizon
        Habits h = walk15Stand10(13);
        assertEquals(13, h.walkedFor());
        assertEquals(13, h.heldFor());
        List<Path> stops = all(Futures.roll(STAND, 0, h, FLAT, 3), "stop@");
        assertEquals(3, stops.size());
        double keepShare = 1, none = 1;
        for (int k = 0; k < 3; k++) keepShare *= 1 - h.switchChance(13 + k);
        for (int k = 0; k < 3; k++) {
            double p = h.stopChance(13 + k);
            // the raw masses add to 1, so a weight is its raw mass
            assertEquals("stop@" + k, stops.get(k).kind());
            assertEquals(keepShare * p * none, stops.get(k).weight(), 1e-12, stops.get(k).kind());
            none *= 1 - p;
        }
        assertTrue(stops.get(2).weight() > 0.5, "the usual walk ends at k = 2");
    }

    @Test
    void startMassIsTheHazardAtEachTicksStand() {
        // as for stops: stood 8 of the usual 10, so the start spike sits at k = 2
        Habits h = walk15Stand10(15);
        for (int i = 0; i < 8; i++) h.add(strafe(0), true);
        assertEquals(8, h.stoodFor());
        List<Path> paths = Futures.roll(STAND, 0, h, FLAT, 3);
        List<Path> starts = all(paths, "start@");
        assertEquals(3, starts.size());
        // a standing target has no switch paths, so keepShare is the whole raw total and cancels
        double none = 1;
        for (int k = 0; k < 3; k++) {
            double p = h.startChance(8 + k);
            assertEquals("start@" + k, starts.get(k).kind());
            assertEquals(p * none, starts.get(k).weight(), 1e-12, starts.get(k).kind());
            none *= 1 - p;
        }
        assertTrue(starts.get(2).weight() > 0.5, "the usual stand ends at k = 2");
    }

    @Test
    void elevenPathsAtMost() {
        List<Path> paths = Futures.roll(STAND, 0, rhythm(2), FLAT, 30);
        assertEquals(11, paths.size());
        assertEquals(6, all(paths, "switch@").size());
        assertEquals(3, all(paths, "stop@").size());
        assertEquals(1, all(paths, "keep").size());
        assertEquals(1, all(paths, "jump").size());
        assertEquals(11, paths.stream().map(Path::kind).distinct().count());
    }

    @Test
    void stopComesAfterTheUsualWalk() {
        Habits h = walk15Stand10(12);
        assertEquals(12, h.walkedFor());
        assertEquals(15, h.medianWalk());
        // walked 12 of a 15-tick walk: the stop is due 3 ticks out
        Path early = heaviest(all(Futures.roll(STAND, 0, h, FLAT, 20), "stop@"));
        assertTrue(tick(early) >= 2 && tick(early) <= 4, early.kind());
        // just started: the stop is 14 ticks out
        Path late = heaviest(all(Futures.roll(STAND, 0, walk15Stand10(1), FLAT, 20), "stop@"));
        assertTrue(tick(late) >= 12, late.kind());
    }

    @Test
    void stopPathWalksOffAfterTheUsualStand() {
        Habits h = walk15Stand10(12);
        assertEquals(10, h.medianStand());
        int ticks = 20;
        Path stop = heaviest(all(Futures.roll(STAND, 0, h, FLAT, ticks), "stop@"));
        int k = tick(stop);
        // A at yaw 0 walks towards +x: stopped and nearly still by k + 10, then walking again from tick k + 10
        assertTrue(stop.x()[k + 10] - stop.x()[k + 9] < 0.01, "still before the restart");
        assertTrue(stop.x()[k + 11] - stop.x()[k + 10] > 0.04, "walks from the restart");
        assertTrue(stop.x()[ticks] - stop.x()[k + 10] > 0.5, "keeps walking");
    }

    @Test
    void startPathStopsAgainAfterTheUsualWalk() {
        Habits h = walk15Stand10(0);
        assertEquals(10, h.stoodFor());
        assertEquals(15, h.medianWalk());
        int ticks = 25;
        Path start = heaviest(all(Futures.roll(STAND, 0, h, FLAT, ticks), "start@"));
        int k = tick(start);
        assertTrue(k + 19 < ticks, start.kind());
        // the move from tick t is x[t + 1] - x[t]; ticks k..k+14 are pushed, so the move keeps near its walking speed
        // up to k + 14, and from k + 15 nothing pushes and only ground drag is left
        double before = start.x()[k + 14] - start.x()[k + 13];
        double last = start.x()[k + 15] - start.x()[k + 14];
        double first = start.x()[k + 16] - start.x()[k + 15];
        assertTrue(last > 0.04, "walks for 15 ticks: " + last);
        assertTrue(last / before > 0.95, "still pushed at k + 14: " + last / before);
        assertEquals(FlightModel.GROUND_DRAG_H, first / last, 1e-9, "let go from k + 15");
        double after = start.x()[k + 19] - start.x()[k + 18];
        assertTrue(after < 0.3 * last, "stopped again: " + after + " against " + last);
    }

    @Test
    void priorStopPathRestartsOnlyPastTheMedianStand() {
        // priors only: the median stand is 20 (the survival 20/(20 + n) reaches one half there), so a stop path in a
        // 30-tick horizon walks off again 20 ticks after its stop and is still before that
        Habits h = new Habits(1);
        h.add(strafe(1), true);
        assertEquals(20, h.medianStand());
        int checked = 0;
        for (Path stop : all(Futures.roll(STAND, 0, h, FLAT, 30), "stop@")) {
            int k = tick(stop);
            if (k + 21 > 30) continue;
            assertTrue(stop.x()[k + 20] - stop.x()[k + 19] < 0.01, stop.kind());
            assertTrue(stop.x()[k + 21] - stop.x()[k + 20] > 0.04, stop.kind());
            checked++;
        }
        assertTrue(checked > 0, "no stop path restarts inside the horizon");
    }

    private static Habits hopper() {
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(strafe(1), true);
        h.landed(true);
        h.landed(true);
        return h;
    }

    /** First index at which the path stands on the flat floor again. */
    private static int landing(Path p) {
        for (int t = 1; t < p.y().length; t++) if (p.y()[t] <= 1e-9) return t;
        throw new AssertionError("never lands: " + p.kind());
    }

    private static double highestAfter(Path p, int from) {
        double top = 0;
        for (int t = from; t < p.y().length; t++) top = Math.max(top, p.y()[t]);
        return top;
    }

    @Test
    void hopperRisesAgainAfterEveryLanding() {
        State falling = new State(0, 3, 0, 0, 0, 0, false);
        List<Path> paths = Futures.roll(falling, 0, hopper(), FLAT, 20);
        double sum = 0;
        for (Path p : paths) {
            sum += p.weight();
            assertFalse(p.kind().equals("jump"));
        }
        assertEquals(1, sum, 1e-9);
        assertFalse(all(paths, "switch@").isEmpty());
        for (Path p : paths) {
            if (p.kind().startsWith("stop@")) continue;
            assertTrue(highestAfter(p, landing(p)) > 0.3, p.kind());
        }
    }

    @Test
    void nonHopperStaysDownAfterLanding() {
        State falling = new State(0, 3, 0, 0, 0, 0, false);
        Habits h = new Habits(1);
        for (int i = 0; i < 5; i++) h.add(strafe(1), true);
        Path keep = of(Futures.roll(falling, 0, h, FLAT, 20), "keep");
        assertEquals(0, highestAfter(keep, landing(keep)), 1e-9);
    }

    @Test
    void hoppingStopPathStopsBeforeLandingStaysDown() {
        State falling = new State(0, 3, 0, 0, 0, 0, false);
        List<Path> stops = all(Futures.roll(falling, 0, hopper(), FLAT, 20), "stop@");
        boolean checked = false;
        for (Path p : stops) {
            if (tick(p) >= landing(p)) continue;
            checked = true;
            assertEquals(0, highestAfter(p, landing(p)), 1e-9, p.kind());
        }
        assertTrue(checked, "a stop path before landing");
    }

    @Test
    void hoppingStartPathStaysDownUntilItStarts() {
        Habits h = stopGo(5);
        for (int i = 0; i < 10; i++) h.add(strafe(1), true);
        for (int i = 0; i < 3; i++) h.add(strafe(0), true);
        h.landed(true);
        h.landed(true);
        int ticks = 30;
        List<Path> starts = all(Futures.roll(STAND, 0, h, FLAT, ticks), "start@");
        assertFalse(starts.isEmpty());
        for (Path p : starts) {
            for (int t = 0; t <= tick(p); t++) assertEquals(0, p.y()[t], 1e-9, p.kind() + " tick " + t);
            if (tick(p) < ticks - 1) assertTrue(highestAfter(p, tick(p) + 1) > 0.3, p.kind());
        }
    }

    /** A bridge along +z ending at z = -1: a player-wide footprint (z ± 0.3) stands on it while z is above -1.3. */
    static final Floor BRIDGE_END = (x, y, z) -> z + 0.3 > -1 && y + 1e-3 >= 0 ? 0 : Double.NEGATIVE_INFINITY;

    @Test
    void sneakingTargetStaysOnItsEdge() {
        // walking backwards (S, facing +z) off the bridge end while sneaking: vanilla's edge guard keeps every
        // grounded path on the bridge; the jump path is left out, as vanilla lets a sneaking jump fly off
        Keys back = new Keys(-1, 0, false, false, true, false);
        Habits h = new Habits(1);
        for (int i = 0; i < 40; i++) h.add(back, true);
        State edge = new State(0, 0, -1.2, 0, 0, -0.036, true);
        List<Path> paths = Futures.roll(edge, 0, h, BRIDGE_END, 20);
        for (Path p : paths) {
            if (p.kind().equals("jump")) continue;
            for (int t = 0; t < p.y().length; t++) assertEquals(0, p.y()[t], 1e-9, p.kind() + " tick " + t);
        }
    }

    @Test
    void speedPotionsCarryFurtherOnTheGroundOnly() {
        Habits h = new Habits(0.7);
        for (int i = 0; i < 30; i++) h.add(new Keys(1, 0, false, true, false, false), true);
        Path plain = of(Futures.roll(STAND, 0, h, FLAT, 40), "keep");
        Path fast = of(Futures.roll(STAND, 0, h, FLAT, 40, 1.4), "keep");
        assertEquals(1.4, fast.z()[40] / plain.z()[40], 0.01);
        State air = new State(0, 200, 0, 0, 0, 0.2, false);
        assertEquals(of(Futures.roll(air, 0, h, FLAT, 5), "keep").z()[5],
                of(Futures.roll(air, 0, h, FLAT, 5, 1.4), "keep").z()[5], 1e-9);
    }
}
