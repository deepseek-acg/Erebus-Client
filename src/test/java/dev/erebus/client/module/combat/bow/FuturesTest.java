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
        // the raw masses already add to 1 (the switch paths carry 1 - keepShare), so normalising leaves them as is
        assertEquals(keepShare * (1 - Math.pow(1 - h.stopChance(), ticks)), sum, 1e-9);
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
        // trust 0 answers every rate with its prior: start 0.05, jump 0.03; one step makes the target a mover
        Habits h = new Habits(0);
        h.add(strafe(1), true);
        h.add(strafe(0), true);
        int ticks = 30;
        List<Path> paths = Futures.roll(STAND, 0, h, FLAT, ticks);
        double keep = of(paths, "keep").weight();
        double start = 0;
        for (Path p : all(paths, "start@")) start += p.weight();
        // a standing target has no switch paths, so everything is a share of keepShare, which cancels: the stand-still
        // story is "no start in 30 ticks" (0.95^30) and then "no jump either" (0.97^30), so keep = 0.95^30 * 0.97^30
        // (about 0.086, never the 0 that carving both out of keep gave) and start/keep = (1 - 0.95^30) / 0.95^30
        // divided by the jump factor 0.97^30
        double noStart = Math.pow(0.95, ticks), noJump = Math.pow(0.97, ticks);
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
}
