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
        Path stop = of(paths, "stop"), keep = of(paths, "keep");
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
        Path stop = of(paths, "stop"), keep = of(paths, "keep");
        assertEquals(keep.x()[3], stop.x()[3], 1e-9);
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
            assertTrue(paths.size() <= 6);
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
        List<Path> paths = Futures.roll(walking, 0, h, FLAT, 12);
        // the first bucket is ticks 0..3 with a near-flat hazard, so its mean tick is 1.48 -> switch@1; only 0 is wrong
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
        for (int ticks = 6; ticks <= 15; ticks++) {
            for (Path p : Futures.roll(STAND, 0, h, FLAT, ticks)) {
                if (p.kind().startsWith("switch@")) {
                    assertTrue(Integer.parseInt(p.kind().substring(7)) > 0, p.kind() + " at horizon " + ticks);
                }
            }
        }
    }
}
