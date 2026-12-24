package dev.erebus.client.module.movement;

import dev.erebus.client.module.movement.antivoid.Footing;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BridgeMathTest {
    private static final double G = 0.08;
    private static final double HW = 0.3;
    private static final double EYE = 1.62;
    private static final double REACH = 4.5;
    private static final BridgeMath.Turn NOW = (x, y, z, face) -> 0;

    /** Full blocks in a set, nothing else: a bridge over the void. */
    private static class Blocks implements BridgeMath.World {
        final Set<Long> solid = new HashSet<>();

        Blocks add(int x, int y, int z) {
            solid.add(BridgeMath.pack(x, y, z));
            return this;
        }

        boolean has(int x, int y, int z) {
            return solid.contains(BridgeMath.pack(x, y, z));
        }

        @Override
        public boolean empty(int x, int y, int z) {
            return !has(x, y, z);
        }

        @Override
        public boolean support(int x, int y, int z) {
            return has(x, y, z);
        }

        @Override
        public double floor(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
            int x0 = (int) Math.floor(minX), z0 = (int) Math.floor(minZ);
            int x1 = Math.max(x0, (int) Math.floor(maxX - 1.0E-7)), z1 = Math.max(z0, (int) Math.floor(maxZ - 1.0E-7));
            for (int y = (int) Math.floor(fromY); y >= (int) Math.floor(toY) - 1; y--) {
                for (int x = x0; x <= x1; x++) {
                    for (int z = z0; z <= z1; z++) {
                        if (has(x, y, z) && y + 1 <= fromY + 1.0E-6) return y + 1;
                    }
                }
            }
            return Double.NEGATIVE_INFINITY;
        }
    }

    /** The same blocks with their sides, as Block Clutch meets the level: what is inside a wall is no landing. */
    private static class Walled extends Blocks {
        private final Footing footing = new Footing(new Footing.Blocks() {
            @Override
            public double topAt(int x, int y, int z, double minX, double minZ, double maxX, double maxZ,
                                double fromY) {
                return has(x, y, z) && y + 1 <= fromY + 1.0E-6 ? y + 1 : Double.NEGATIVE_INFINITY;
            }

            @Override
            public boolean covers(int x, int y, int z, double minX, double minZ, double maxX, double maxZ,
                                  double from, double to) {
                return has(x, y, z);
            }

            @Override
            public double slide(int x, int y, int z, int axis, double[] box, double by) {
                if (!has(x, y, z)) return by;
                int[] at = {x, y, z};
                for (int a = 0; a < 3; a++) {
                    if (a != axis && (at[a] + 1 <= box[a] + 1.0E-7 || at[a] >= box[a + 3] - 1.0E-7)) return by;
                }
                double gap = by > 0 ? at[axis] - box[axis + 3] : box[axis] - at[axis] - 1;
                return gap < -1.0E-7 || gap >= Math.abs(by) ? by : Math.signum(by) * Math.max(gap, 0);
            }
        });

        @Override
        public double floor(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
            return footing.below(minX, minZ, maxX, maxZ, fromY, toY);
        }

        @Override
        public double slide(int axis, double[] box, double by) {
            return footing.slide(axis, box, by);
        }
    }

    /** Two platforms 7 wide with a gap from z 0 to {@code gap} between them, {@code deep} blocks deep, tops at 64. */
    private static <T extends Blocks> T gap(T w, int gap, int deep) {
        for (int x = -3; x <= 3; x++) {
            for (int y = 64 - deep; y < 64; y++) {
                for (int z = 0; z < 8; z++) {
                    w.add(x, y, -1 - z);
                    w.add(x, y, gap + z);
                }
            }
        }
        return w;
    }

    /** The first tick in the air of a sprint jump towards +z that left the ground at {@code z}, W still held. */
    private static BridgeMath.Body sprintJump(double z) {
        double v = 0.153 + 0.1274 + 0.2; // running, the jump tick's push, the jump's boost
        return new BridgeMath.Body(0.5, 64.42, z + v, 0, (0.42 - G) * BridgeMath.DRAG, v * 0.546, G, HW,
                BridgeMath.HEIGHT, EYE, 0, false, 0.546, 0, 0.026);
    }

    /**
     * A jump that comes up short goes down the side of the far platform. Each block of that side has a top, and a
     * forecast that knows no walls came down on the second one, inside the platform: Block Clutch took the jump for
     * a safe one and let it fall, on any far side more than a block deep.
     */
    @Test
    void aJumpIntoTheSideOfAThickPlatformIsNoLanding() {
        for (double z = -0.4; z <= 0.21; z += 0.1) {
            assertTrue(BridgeMath.fly(sprintJump(z), gap(new Blocks(), 4, 3), List.of(), 120).lands(), "no walls " + z);
            Walled w = gap(new Walled(), 4, 3);
            BridgeMath.Flight f = BridgeMath.fly(sprintJump(z), w, List.of(), 120);
            assertFalse(f.lands(), "from " + z);
            assertNotNull(BridgeMath.plan(BridgeMath.coast(sprintJump(z)), w, NOW, 6, 4, REACH, 30, 120, true, 64),
                    "from " + z);
        }
        BridgeMath.Flight made = BridgeMath.fly(sprintJump(0.2), gap(new Walled(), 3, 3), List.of(), 120);
        assertTrue(made.lands());
        assertEquals(64, made.at(made.land())[1], 1e-9);
    }

    /**
     * A hard hit off a platform touches down over the third block and slides past its end. Only the shortest runs were
     * tried, each was left out for that slide, and the fall got no catch at all; a block more holds it.
     */
    @Test
    void aHardHitThatSlidesOffTheShortestRunGetsALongerOne() {
        Walled w = new Walled();
        for (int x = -3; x <= 3; x++) for (int z = 1; z <= 9; z++) w.add(x, 63, -z);
        BridgeMath.Body b = new BridgeMath.Body(0.5, 64.36, -0.432, 0, 0.2744, 0.4914, G, HW, BridgeMath.HEIGHT, EYE,
                0, false, 0.546, 0, 0);
        BridgeMath.Plan p = BridgeMath.plan(b, w, (x, y, z, f) -> 2, 6, 4, REACH, 30, 120, true, 64);
        assertNotNull(p);
        assertEquals(64, p.flight().at(p.flight().land())[1], 1e-9);
        assertTrue(BridgeMath.holds(p.flight(), b, w, p.steps()));
        assertTrue(p.steps().size() <= 5, p.steps().toString());
    }

    /**
     * With time in hand the blocks go in at the height the player left, one after the other as they fly over them, not
     * all at the end a block or two further down, where they could not even jump back up. (From further back than
     * this the eye never gets past the block that would leave room to spare.)
     */
    @Test
    void anEarlyCatchIsLevelAndSpreadOut() {
        for (double z = -0.4; z <= 0.21; z += 0.1) {
            BridgeMath.Body b = BridgeMath.coast(sprintJump(z));
            BridgeMath.Plan p = BridgeMath.plan(b, gap(new Walled(), 5, 3), (x, y, c, f) -> 3, 6, 4, REACH, 30, 120,
                    true, 64);
            assertNotNull(p, "from " + z);
            assertEquals(64, p.flight().at(p.flight().land())[1], 1e-9, "from " + z);
            assertTrue(p.first().tick() <= 6, "from " + z + ": " + p.steps());
        }
    }

    /**
     * Knocked across a gap, the far side can be nearer in blocks than the side left behind, but a run out from there
     * goes down all at once with its last block due as the feet arrive: one late click and it was a fall.
     */
    @Test
    void aRunWithTicksToSpareBeatsABurstAtTheEnd() {
        Walled w = gap(new Walled(), 5, 3);
        BridgeMath.Body b = new BridgeMath.Body(0.5, 64, -1.332, 0, 0.36, 0.9, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.546, 0, 0);
        BridgeMath.Plan p = BridgeMath.plan(b, w, (x, y, z, f) -> 3, 6, 4, REACH, 30, 120, true, 64);
        assertNotNull(p);
        assertEquals(3, BridgeMath.slack(p, b), p.steps().toString());
    }

    /** Below the world there is nothing to land on: a flight ends there, and says it doesn't land. */
    @Test
    void aFlightEndsAtTheBottomOfTheWorld() {
        Blocks w = new Blocks() {
            @Override
            public double bottom() {
                return 50;
            }
        };
        BridgeMath.Flight f = BridgeMath.fly(sprintJump(0), w, List.of(), 120);
        BridgeMath.Flight full = BridgeMath.fly(sprintJump(0), new Blocks(), List.of(), 120);
        assertFalse(f.lands());
        assertTrue(f.path().length < 40, "ticks " + f.path().length);
        for (int i = 0; i < f.path().length; i++) assertEquals(full.at(i)[1], f.at(i)[1], 1e-12);
        assertTrue(f.at(1000)[1] < 50);
    }

    /**
     * A floating staircase descending along +z made of stair blocks: at column z its base is 63 - z, with a full-width
     * lower half at base + 0.5 and an upper step at base + 1 on the lower-z half. The floor lookup follows the shape
     * parts under the footprint, as Minecraft's stair collision shape is read.
     */
    private static class FloatingStairs extends Blocks {
        @Override
        public double floor(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
            return ClutchMath.shapeFloor((x, y, z, fx0, fz0, fx1, fz1, feet) -> {
                if (x != 0 || z < 0) return Double.NEGATIVE_INFINITY;
                int base = 63 - z;
                if (y != base) return Double.NEGATIVE_INFINITY;
                java.util.List<double[]> boxes = java.util.List.of(
                        new double[]{x, base, z, x + 1, base + 0.5, z + 1},
                        new double[]{x, base + 0.5, z, x + 1, base + 1, z + 0.5});
                return ClutchMath.shapeTop(boxes, fx0, fz0, fx1, fz1, feet);
            }, minX, minZ, maxX, maxZ, fromY, toY);
        }
    }

    /** A one-wide bridge along x at y 63, over nothing. */
    private static Blocks bridge() {
        Blocks b = new Blocks();
        for (int x = -20; x <= 20; x++) b.add(x, 63, 0);
        return b;
    }

    /** A one-wide bridge along z at y 63, for jumps along it. */
    private static Blocks bridgeAlongZ() {
        Blocks b = new Blocks();
        for (int z = -20; z <= 20; z++) b.add(0, 63, z);
        return b;
    }

    /** Standing on the bridge, just hit: the knockback's motion, the first tick's drag the block's (0.6 × 0.91). */
    private static BridgeMath.Body hit(double vx, double vy, double vz) {
        return new BridgeMath.Body(0.5, 64, 0.5, vx, vy, vz, G, HW, BridgeMath.HEIGHT, EYE, 0, true, 0.6 * 0.91, 0, 0);
    }

    /**
     * The counts behind Block Clutch's catch log: a plan that is found counts the runs that passed, one with too
     * short a reach counts the blocks that were clear of the hitbox but out of reach, and one whose turn leaves every
     * face out says so. Counting changes nothing about the plan.
     */
    @Test
    void statsSayWhyNoRunWasPlanned() {
        Blocks w = bridge();
        BridgeMath.Body b = hit(0, 0.4, 0.7);
        BridgeMath.Stats ok = new BridgeMath.Stats();
        BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 5, 1.5, REACH, 40, 200, false, Double.NaN, ok);
        assertNotNull(p);
        assertEquals(BridgeMath.plan(b, w, NOW, 5, 1.5, REACH, 40, 200, false, Double.NaN).steps(), p.steps());
        assertTrue(ok.cells > 0 && ok.runs > 0 && ok.timed > 0, ok.toString());
        assertEquals(0, ok.minTurn);

        BridgeMath.Stats near = new BridgeMath.Stats();
        assertNull(BridgeMath.plan(b, w, NOW, 5, 1.5, 0.5, 40, 200, false, Double.NaN, near));
        assertTrue(near.reach > 0, near.toString());
        assertEquals(0, near.timed);

        BridgeMath.Stats blind = new BridgeMath.Stats();
        assertNull(BridgeMath.plan(b, w, (x, y, z, f) -> -1, 5, 1.5, REACH, 40, 200, false, Double.NaN, blind));
        assertTrue(blind.turnOut > 0, blind.toString());
        assertEquals(-1, blind.minTurn);
    }

    /** In the air the flight is Auto MLG's, and over nothing it never lands. */
    @Test
    void flightMatchesTheClutchForecast() {
        Blocks ground = new Blocks();
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) ground.add(x, 0, z);
        BridgeMath.Body air = new BridgeMath.Body(0.5, 20, 0.5, 0.2, 0.3, -0.1, G, HW, BridgeMath.HEIGHT, EYE, 0, false, 0, 0, 0);
        BridgeMath.Flight f = BridgeMath.fly(air, ground, List.of(), 200);
        ClutchMath.Landing l = ClutchMath.land(0.5, 20, 0.5, 0.2, 0.3, -0.1, G, HW, 0, false, ground::floor, 200);
        assertNotNull(l);
        assertEquals(l.tick(), f.touch());
        assertEquals(l.fall(), f.fall(), 1e-6);
        assertEquals(l.x(), f.at(f.touch())[0], 1e-6);
        // then it slides on along the ground until it stops
        assertTrue(f.land() > f.touch());
        assertEquals(l.y(), f.at(f.land())[1], 1e-9);
        assertFalse(BridgeMath.fly(hit(0, 0.4, 0.7), bridge(), List.of(), 200).lands());
    }

    /**
     * A sprint hit (0.7 out, 0.4 up) takes you about 3.8 blocks out before you are back down at the bridge's height: a
     * block out from the bridge a tick, each once you are past the face it goes on, and the fourth to stop you with room
     * to spare instead of on the third block's edge.
     */
    @Test
    void sprintHitIsCaughtWithRoomToSpare() {
        Blocks w = bridge();
        BridgeMath.Body b = hit(0, 0.4, 0.7);
        BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 5, 1.5, REACH, 40, 200, true);
        assertNotNull(p);
        assertEquals(4, p.steps().size());
        assertEquals(BridgeMath.GOOD_MARGIN, BridgeMath.margin(p.flight(), b, w, p.steps()), 1e-9);
        for (BridgeMath.Step s : p.steps()) {
            assertEquals(0, s.x());
            assertTrue(s.y() == 63 || s.y() == 64, "y " + s.y());
            // the eye is on the outer side of the face when it is clicked
            assertTrue(BridgeMath.reaches(p.flight().at(s.tick()), b, s, REACH));
        }
        assertTrue(p.flight().lands());
        assertTrue(p.flight().fall() < 1.5);
        assertTrue(p.flight().land() > p.steps().get(p.steps().size() - 1).tick());
        // staying at the bridge's height works too, the last block once you are past the one before
        BridgeMath.Plan level = BridgeMath.plan(b, new Blocks() {
            { solid.addAll(w.solid); }

            @Override
            public boolean empty(int x, int y, int z) {
                return y == 63 && super.empty(x, y, z);
            }
        }, NOW, 5, 1.5, REACH, 40, 200, true);
        assertNotNull(level);
        assertEquals(4, level.steps().size());
        for (int j = 0; j < level.steps().size(); j++) {
            BridgeMath.Step s = level.steps().get(j);
            assertEquals(j + 1, s.z());
            assertEquals(63, s.y());
            assertEquals(3, s.face()); // south, on the one before
            assertTrue(level.flight().at(s.tick())[2] > s.sz() + 1);
        }
        assertEquals(64, level.flight().at(level.flight().land())[1], 1e-9);
    }

    /**
     * The run one level above the bridge lands sooner, but is left out when the take-off height is known: the run at the
     * bridge's own height wins, even with the same blocks and the same room. This is the "goes up a block" case.
     */
    @Test
    void noStepAboveTheTakeOffHeight() {
        BridgeMath.Plan p = BridgeMath.plan(hit(0, 0.4, 0.7), bridge(), NOW, 5, 1.5, REACH, 40, 200, true, 64);
        assertNotNull(p);
        for (BridgeMath.Step s : p.steps()) assertEquals(63, s.y(), "step y " + s.y());
        assertEquals(64, p.flight().at(p.flight().land())[1], 1e-9);
    }


    /** The take-off helper: only the first upward tick off the ground, not a landing, a walk off or a knock. */
    @Test
    void onlyAnUpwardJumpOffTheGroundIsATakeOff() {
        assertTrue(BridgeMath.tookOff(true, 0.3332, false, false, false, false, false));
        assertFalse(BridgeMath.tookOff(false, 0.3332, false, false, false, false, false), "still on the ground");
        assertFalse(BridgeMath.tookOff(true, -0.1552, false, false, false, false, false), "a walk off");
        assertFalse(BridgeMath.tookOff(true, 0.3332, true, false, false, false, false), "a knock");
        assertFalse(BridgeMath.tookOff(true, 0.3332, false, true, false, false, false), "in water");
        assertFalse(BridgeMath.tookOff(true, 0.3332, false, false, true, false, false), "in lava");
        assertFalse(BridgeMath.tookOff(true, 0.3332, false, false, false, true, false), "on a ladder");
        assertFalse(BridgeMath.tookOff(true, 0.3332, false, false, false, false, true), "in a vehicle");
    }

    /**
     * Walking on the lower half of a floating stair block is still standing on the stair: the block's upper step is
     * above the feet, but its lower half is under the hitbox, so the flight lands there instead of running off into
     * the void and starting a catch.
     */
    @Test
    void standingAndSlowlyWalkingOnTheLowerHalfOfStairsLandsOnTheStair() {
        Blocks stairs = new FloatingStairs();
        BridgeMath.Body still = new BridgeMath.Body(0.5, 63.5, 0.6, 0, 0, 0, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Flight a = BridgeMath.fly(still, stairs, List.of(), 120);
        assertTrue(a.lands(), "standing on the lower half must find the stair");
        assertEquals(63.5, a.at(a.land())[1], 1e-9);
        BridgeMath.Body walking = new BridgeMath.Body(0.5, 63.5, 0.6, 0, 0, 0.08, G, HW, BridgeMath.HEIGHT, EYE, 0,
                true, 0.6 * 0.91, 0, 0.08);
        BridgeMath.Flight b = BridgeMath.fly(walking, stairs, List.of(), 120);
        assertTrue(b.lands(), "walking down must reach a step");
        assertTrue(b.at(b.land())[1] <= 63.5 + 1e-9, "landed at " + b.at(b.land())[1]);
    }

    /** Each step down a floating staircase finds its own lower half as floor at normal walking speed. */
    @Test
    void everyStairStepFindsItsLowerHalfAsFloor() {
        Blocks stairs = new FloatingStairs();
        for (int step = 0; step < 6; step++) {
            double y = 63.5 - step;
            BridgeMath.Body walk = new BridgeMath.Body(0.5, y, 0.6 + step, 0, 0, 0.216, G, HW,
                    BridgeMath.HEIGHT, EYE, 0, true, 0.6 * 0.91, 0, 0.02);
            BridgeMath.Flight f = BridgeMath.fly(walk, stairs, List.of(), 120);
            assertTrue(f.lands(), "step " + step + " must find the stair");
            assertTrue(f.at(f.land())[1] <= y + 1e-9, "step " + step + " landed at " + f.at(f.land())[1]);
        }
    }

    /**
     * A single step down is walking, not a fall: one block below the take-off height with a floor there is left alone,
     * while a jump above the take-off height, a fall past the step and the void off a bridge are not.
     */
    @Test
    void aStepDownIsNotAFall() {
        Blocks w = new Blocks().add(0, 62, 0); // its top is 63: one below a take-off at 64
        BridgeMath.Body stepping = new BridgeMath.Body(0.5, 63.9, 0.5, 0, -0.1552, 0, G, HW, BridgeMath.HEIGHT, EYE, 0,
                false, BridgeMath.AIR_DRAG, 0, 0);
        assertTrue(BridgeMath.stepsDown(stepping, w, 64));
        // on the ground: not falling at all
        assertFalse(BridgeMath.stepsDown(new BridgeMath.Body(0.5, 63.9, 0.5, 0, -0.1552, 0, G, HW,
                BridgeMath.HEIGHT, EYE, 0, true, 0.6 * 0.91, 0, 0), w, 64));
        // off to the side over the void, with nothing within a step below
        assertFalse(BridgeMath.stepsDown(new BridgeMath.Body(0.5, 63.9, 1.5, 0, -0.1552, 0, G, HW,
                BridgeMath.HEIGHT, EYE, 0, false, BridgeMath.AIR_DRAG, 0, 0), bridge(), 64));
        // above the take-off: a jump
        assertFalse(BridgeMath.stepsDown(new BridgeMath.Body(0.5, 64.33, 0.5, 0, 0.2, 0, G, HW,
                BridgeMath.HEIGHT, EYE, 0, false, BridgeMath.AIR_DRAG, 0, 0), w, 64));
        // dropped past the lower step
        assertFalse(BridgeMath.stepsDown(new BridgeMath.Body(0.5, 62.5, 0.5, 0, -0.3, 0, G, HW,
                BridgeMath.HEIGHT, EYE, 0, false, BridgeMath.AIR_DRAG, 0, 0), w, 64));
        assertFalse(BridgeMath.stepsDown(stepping, w, Double.NaN));
        // the bridge under a jump is at the take-off height (above the feet once off it), not a lower floor
        BridgeMath.Body jumped = new BridgeMath.Body(0.5, 63.0, 0.5, 0, -0.3, 0, G, HW, BridgeMath.HEIGHT, EYE, 0,
                false, BridgeMath.AIR_DRAG, 0, 0);
        assertFalse(BridgeMath.stepsDown(jumped, bridge(), 64));
    }

    /** The own-fall gate leaves on-ground walking and step-downs alone, but never a leap or a real fall. */
    @Test
    void ownFallGateCoversGroundStepDownLeapAndVoid() {
        Blocks lower = new Blocks().add(0, 62, 0);
        BridgeMath.Body stepping = new BridgeMath.Body(0.5, 63.9, 0.5, 0, -0.1552, 0, G, HW, BridgeMath.HEIGHT, EYE, 0,
                false, BridgeMath.AIR_DRAG, 0, 0);
        assertTrue(BridgeMath.ownFallIsWalked(true, false, stepping, lower, 64), "still on the ground");
        assertTrue(BridgeMath.ownFallIsWalked(false, false, stepping, lower, 64), "only a step down");
        assertFalse(BridgeMath.ownFallIsWalked(true, true, stepping, lower, 64), "a leap is caught at take-off");
        assertFalse(BridgeMath.ownFallIsWalked(false, true, stepping, lower, 64), "a leap is never deferred");
        BridgeMath.Body falling = new BridgeMath.Body(0.5, 63.9, 1.5, 0, -0.1552, 0, G, HW, BridgeMath.HEIGHT, EYE, 0,
                false, BridgeMath.AIR_DRAG, 0, 0);
        assertFalse(BridgeMath.ownFallIsWalked(false, false, falling, bridge(), 64), "a real fall into the void");
    }

    /** A take-off on a slab is at the feet, so a full block in the cell above is still above it. */
    @Test
    void aSlabTakeOffStillRejectsAFullBlockAboveIt() {
        // a 0.5 tolerance would call a block top at 65 level with feet at 64.5; the real feet height is not
        assertNull(BridgeMath.plan(hit(0, 0.5, 0.7), bridge(), NOW, 5, 1.5, REACH, 40, 200, true, 64.5));
    }

    /** The first air tick, with the real 0.3332 up: the plan stays at the take-off height. */
    @Test
    void theFirstAirTickPlansNoHigherThanTheTakeOff() {
        BridgeMath.Body real = new BridgeMath.Body(0.5, 64.9, 1.6, 0, 0.2, 0.35, G, HW, BridgeMath.HEIGHT, EYE, 0, false,
                0.6 * 0.91, 0, 0);
        BridgeMath.Plan p = BridgeMath.plan(real, bridge(), NOW, 4, 1.5, REACH, 40, 200, false, 64);
        assertNotNull(p);
        for (BridgeMath.Step s : p.steps()) assertTrue(s.y() + 1 <= 64 + BridgeMath.REST_EPS, "top " + (s.y() + 1));
    }


    /**
     * A Knockback I hit (0.7 out) comes to rest 0.12 past the end of the third block: held by the 0.15 that must be over
     * it, but nothing to spare. The plan takes a fourth block and comes to rest with {@link BridgeMath#GOOD_MARGIN}.
     */
    @Test
    void aRunOnTheEdgeGetsItsSpareBlock() {
        Blocks w = bridge();
        BridgeMath.Body b = hit(0, 0.4, 0.7);
        BridgeMath.Plan tight = BridgeMath.plan(b, w, NOW, 3, 1.5, REACH, 40, 200, false, 64);
        assertNotNull(tight);
        assertEquals(3, tight.steps().size());
        double before = BridgeMath.margin(tight.flight(), b, w, tight.steps());
        assertTrue(before < BridgeMath.GOOD_MARGIN - 0.05, "margin " + before);
        BridgeMath.Plan spare = BridgeMath.plan(b, w, NOW, 4, 1.5, REACH, 40, 200, true, 64);
        assertNotNull(spare);
        assertEquals(4, spare.steps().size());
        assertEquals(BridgeMath.GOOD_MARGIN, BridgeMath.margin(spare.flight(), b, w, spare.steps()), 1e-9);
        BridgeMath.Step extra = spare.steps().get(3);
        assertEquals(4, extra.z());
        assertEquals(63, extra.y());
        // the first three are the same run, at the same ticks
        assertEquals(tight.steps(), spare.steps().subList(0, 3));
        // it goes in before the player comes to rest on it, never into the hitbox
        assertTrue(extra.tick() <= spare.flight().land(), "tick " + extra.tick());
        assertFalse(BridgeMath.inside(spare.flight().at(extra.tick()), b, extra));
    }

    /** No room for a spare under Max blocks, or none needed: the fewest blocks that leave room, as before. */
    @Test
    void noExtraBlockPastMaxBlocksOrWhereThereIsRoom() {
        Blocks w = bridge();
        assertEquals(3, BridgeMath.plan(hit(0, 0.4, 0.7), w, NOW, 3, 1.5, REACH, 40, 200, true).steps().size());
        BridgeMath.Body plain = hit(0, 0.4, 0.4);
        BridgeMath.Plan p = BridgeMath.plan(plain, w, NOW, 5, 1.5, REACH, 40, 200, true);
        assertEquals(BridgeMath.plan(plain, w, NOW, 5, 1.5, REACH, 40, 200, false).steps(), p.steps());
        assertEquals(BridgeMath.GOOD_MARGIN, BridgeMath.margin(p.flight(), plain, w, p.steps()), 1e-9);
    }

    /** With the run already down and the player sliding to its edge, the spare block comes on its own. */
    @Test
    void aRunThatIsDownGetsItsSpareBlock() {
        Blocks w = bridge().add(0, 63, 1).add(0, 63, 2).add(0, 63, 3);
        // just touched down on the third block, sliding outwards (from the Knockback I flight)
        BridgeMath.Body b = new BridgeMath.Body(0.5, 64, 3.79, 0, -0.0784, 0.149, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Plan pad = BridgeMath.pad(b, w, NOW, 1.5, REACH, 200, 5);
        assertNotNull(pad);
        assertEquals(1, pad.steps().size());
        assertEquals(4, pad.first().z());
        // the tick the eye is past the third block's outer face, sliding slowly now: the click goes now
        BridgeMath.Body edge = new BridgeMath.Body(0.5, 64, 4.023, 0, -0.0784, 0.0444, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Plan now = BridgeMath.pad(edge, w, NOW, 1.5, REACH, 200, 5);
        assertNotNull(now);
        assertEquals(0, now.first().tick());
        // already standing with room: nothing more
        BridgeMath.Body still = new BridgeMath.Body(0.5, 64, 2.5, 0, -0.0784, 0, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        assertNull(BridgeMath.pad(still, w, NOW, 1.5, REACH, 200, 5));
        // once the fourth is down too, the room is there and the padding stops
        Blocks with = bridge().add(0, 63, 1).add(0, 63, 2).add(0, 63, 3).add(0, 63, 4);
        BridgeMath.Body rest = new BridgeMath.Body(0.5, 64, 4.116, 0, -0.0784, 0, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        assertNull(BridgeMath.pad(rest, with, NOW, 1.5, REACH, 200, 5));
        assertEquals(BridgeMath.GOOD_MARGIN, BridgeMath.margin(BridgeMath.fly(rest, with, List.of(), 200), rest, with,
                List.of()), 1e-9);
    }

    /** Over the void a knock of 0.5, 0.7 or 0.9 blocks a tick ends with room to spare, not on the edge. */
    @Test
    void anyKnockComesToRestWithRoomToSpare() {
        for (double vz : new double[]{0.5, 0.7, 0.9}) {
            Blocks w = bridge();
            BridgeMath.Body b = hit(0, 0.4, vz);
            BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 5, 1.5, REACH, 40, 200, true);
            assertNotNull(p, "vz " + vz);
            double m = BridgeMath.margin(p.flight(), b, w, p.steps());
            assertTrue(m >= BridgeMath.GOOD_MARGIN - 1.0E-9, "vz " + vz + ": margin " + m);
        }
    }

    /** A landing on solid ground has all the room it needs: no extra block is ever planned. */
    @Test
    void solidGroundNeedsNoExtraBlock() {
        Blocks w = new Blocks();
        for (int x = -20; x <= 20; x++) for (int z = -20; z <= 20; z++) w.add(x, 60, z);
        BridgeMath.Body b = new BridgeMath.Body(0.5, 61, 0.5, 0, -0.0784, 0, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Flight f = BridgeMath.fly(b, w, List.of(), 200);
        assertTrue(BridgeMath.holds(f, b, w, List.of()));
        assertEquals(BridgeMath.GOOD_MARGIN, BridgeMath.margin(f, b, w, List.of()), 1e-9);
        assertNull(BridgeMath.pad(b, w, NOW, 1.5, REACH, 200, 5));
    }

    /** A walking jump along a one-wide bridge comes down on it, further along. */
    @Test
    void aJumpAlongTheBridgeLandsOnIt() {
        Blocks w = bridgeAlongZ();
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 0.5, 0, 0, 0.216, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Flight f = BridgeMath.fly(BridgeMath.jump(stand, 1, 0, 0, false, 0.1, 0.02, 0.42), w, List.of(), 200);
        assertTrue(f.lands());
        assertEquals(64, f.at(f.land())[1], 1e-9);
        assertTrue(f.at(f.land())[2] > 2, "rest " + f.at(f.land())[2]);
    }

    /** A jump straight up comes back down where it started. */
    @Test
    void aJumpInPlaceLandsWhereItStarted() {
        Blocks w = bridgeAlongZ();
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 0.5, 0, 0, 0, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Flight f = BridgeMath.fly(BridgeMath.jump(stand, 0, 0, 0, false, 0.1, 0.02, 0.42), w, List.of(), 200);
        assertTrue(f.lands());
        assertEquals(0.5, f.at(f.land())[2], 1e-9);
        assertTrue(f.at(4)[1] > 65, "about a block and a quarter up");
    }

    /** A sprint jump off the end of a bridge misses it, and a run of blocks catches it on the way down. */
    @Test
    void aSprintJumpOffTheEndIsCaughtOnBlocks() {
        Blocks w = bridgeAlongZ();
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 20.5, 0, 0, 0.216, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Body jump = BridgeMath.jump(stand, 1, 0, 0, true, 0.13, 0.026, 0.42);
        assertFalse(BridgeMath.fly(jump, w, List.of(), 200).lands(), "the jump misses the bridge");
        BridgeMath.Plan p = BridgeMath.plan(jump, w, NOW, 5, 1.5, REACH, 40, 200, true);
        assertNotNull(p);
        assertTrue(p.flight().lands());
        assertTrue(BridgeMath.holds(p.flight(), jump, w, p.steps()));
        assertEquals(24, p.steps().get(p.steps().size() - 1).z());
    }

    /**
     * A jump off the lip with the movement key held: the key's air push carries you into the void, while letting go
     * soon after take-off lands you back on the bridge. The plan must be made for the arc with the key, or there is
     * nothing to catch; a plan for the arc without it is null. The S case is the same arc from the other facing.
     */
    @Test
    void aHeldJumpOffTheLipIsPlannedOnItsOwnArc() {
        Blocks w = bridgeAlongZ();
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 19.8, 0, 0, 0.0546, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        for (float forward : new float[]{1, -1}) { // W, and S with the player facing the other way
            BridgeMath.Body jump = BridgeMath.jump(stand, forward, 0, forward > 0 ? 0 : 180, false, 0.1, 0.02, 0.42);
            assertFalse(BridgeMath.fly(jump, w, List.of(), 200).lands(), "the held arc misses the bridge");
            BridgeMath.Plan p = BridgeMath.plan(jump, w, NOW, 5, 1.5, REACH, 30, 200, true, 64);
            assertNotNull(p, "a run is planned under the held arc");
            assertTrue(BridgeMath.holds(p.flight(), jump, w, p.steps()));
            BridgeMath.Body released = new BridgeMath.Body(jump.x(), jump.y(), jump.z(), jump.vx(), jump.vy(),
                    jump.vz(), jump.gravity(), jump.halfWidth(), jump.height(), jump.eye(), jump.fallSoFar(),
                    jump.onGround(), jump.groundDrag(), 0, 0);
            assertTrue(BridgeMath.fly(released, w, List.of(), 200).lands(), "letting go lands on the bridge");
            assertNull(BridgeMath.plan(released, w, NOW, 5, 1.5, REACH, 30, 200, true, 64),
                    "and leaves nothing to catch: the plan must not be made for this arc");
        }
    }

    /** Letting the keys go plans the coasted body; keeping them plans the body with their push. */
    @Test
    void theCatchPlansTheBodyItWillSteer() {
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 19.8, 0, 0, 0.0546, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Body held = BridgeMath.jump(stand, 1, 0, 0, false, 0.1, 0.02, 0.42);
        BridgeMath.Body released = BridgeMath.catchBody(held, true);
        assertEquals(0, released.ax(), 0);
        assertEquals(0, released.az(), 0);
        assertSame(held, BridgeMath.catchBody(held, false), "keys not let go: no change");
    }

    /**
     * A sprint jump with the key held is out past any run, but the jump after letting go is not: the fallback must
     * plan the body with no input push, not the coast of the held one (which keeps the ground push the release drops).
     */
    @Test
    void aHeldSprintJumpIsCaughtOnItsReleasedArc() {
        Blocks w = bridgeAlongZ();
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 19.8, 0, 0, 0.13 * 0.546, G, HW, BridgeMath.HEIGHT, EYE, 0,
                true, 0.6 * 0.91, 0, 0);
        BridgeMath.Body held = BridgeMath.jump(stand, 1, 0, 0, true, 0.13, 0.026, 0.42);
        assertNull(BridgeMath.plan(held, w, NOW, 2, 1.5, REACH, 40, 120, true, 64),
                "the held arc takes three blocks: two are not enough");
        BridgeMath.Body released = BridgeMath.jump(stand, 0, 0, 0, true, 0.13, 0.026, 0.42);
        assertEquals(0, released.ax(), 0);
        assertEquals(0, released.az(), 0);
        assertTrue(released.vz() < held.vz(), "letting go drops the ground push");
        BridgeMath.Plan p = BridgeMath.plan(released, w, NOW, 6, 1.5, REACH, 40, 120, true, 64);
        assertNotNull(p, "the released arc can be caught");
        assertTrue(BridgeMath.holds(p.flight(), released, w, p.steps()));
    }

    /**
     * The take-off catch keeps the keys through the jump and plans the jump's own coast: the ground push is kept for
     * the jump tick, and the air push is let go after it. This is the plan that starts on the take-off tick.
     */
    @Test
    void aHeldSprintJumpIsCaughtOnItsOwnCoast() {
        Blocks w = bridgeAlongZ();
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 19.8, 0, 0, 0.13 * 0.546, G, HW, BridgeMath.HEIGHT, EYE, 0,
                true, 0.6 * 0.91, 0, 0);
        BridgeMath.Body held = BridgeMath.jump(stand, 1, 0, 0, true, 0.13, 0.026, 0.42);
        assertNull(BridgeMath.plan(held, w, NOW, 2, 1.5, REACH, 40, 120, true, 64),
                "the held arc takes three blocks: two are not enough");
        BridgeMath.Body coast = BridgeMath.coast(held);
        assertEquals(0, coast.ax(), 0);
        assertEquals(0, coast.az(), 0);
        BridgeMath.Plan p = BridgeMath.plan(coast, w, NOW, 6, 1.5, REACH, 40, 120, true, 64);
        assertNotNull(p, "the jump's own coast can be caught");
        assertTrue(BridgeMath.holds(p.flight(), coast, w, p.steps()));
    }

    /**
     * The catch is deferred past the take-off: the first tick in the air has the real body with the jump's momentum and
     * the air push let go. A run must be planned from that body; this is the path a jump with no held plan takes.
     */
    @Test
    void aHeldSprintJumpIsCaughtFromItsFirstAirBody() {
        Blocks w = bridgeAlongZ();
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 19.8, 0, 0, 0.13 * 0.546, G, HW, BridgeMath.HEIGHT, EYE, 0,
                true, 0.6 * 0.91, 0, 0);
        BridgeMath.Body jump = BridgeMath.jump(stand, 1, 0, 0, true, 0.13, 0.026, 0.42);
        // the first tick in the air: the jump's velocity, no ground, and no air push once the key is let go
        BridgeMath.Body air = new BridgeMath.Body(jump.x(), jump.y(), jump.z(), jump.vx(), 0.3332, jump.vz(), G, HW,
                BridgeMath.HEIGHT, EYE, 0, false, 0.6 * 0.91, 0, 0);
        BridgeMath.Body released = BridgeMath.coast(air);
        BridgeMath.Plan p = BridgeMath.plan(released, w, NOW, 6, 1.5, REACH, 40, 120, true, 64);
        assertNotNull(p, "the real first-air arc can be caught");
        assertTrue(BridgeMath.holds(p.flight(), released, w, p.steps()));
    }

    /**
     * A walk jump from further in lands back on the bridge once the keys are let go, so there is no run for that arc:
     * it is the save case, with no block. The held arc itself has a two-block run now that the planner times later
     * blocks against the ones already placed; the module checks this keys-only save before taking that catch.
     */
    @Test
    void aHeldWalkJumpThatLettingGoSavesIsNotACatch() {
        Blocks w = bridgeAlongZ();
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 20.4, 0, 0, 0.0546, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Body held = BridgeMath.jump(stand, 1, 0, 0, false, 0.1, 0.02, 0.42);
        assertNotNull(BridgeMath.plan(held, w, NOW, 5, 1.5, REACH, 30, 120, true, 64),
                "the held arc can be caught on blocks");
        BridgeMath.Body released = BridgeMath.jump(stand, 0, 0, 0, false, 0.1, 0.02, 0.42);
        BridgeMath.Flight f = BridgeMath.fly(released, w, List.of(), 120);
        assertTrue(f.lands());
        assertTrue(BridgeMath.holds(f, released, w, List.of()));
        assertNull(BridgeMath.plan(released, w, NOW, 5, 1.5, REACH, 30, 120, true, 64),
                "it lands on the bridge, so it is a save and not a catch");
    }

    /**
     * A jump flies over the blocks instead of onto them, and a block can only be placed once the eye is past its face:
     * the shortest run left less than {@link BridgeMath#GOOD_MARGIN}. The plan now takes the run a block longer. And
     * where a run is down with the player still sliding out over its last block, the block past it goes in while they
     * do (the hitbox is above the cell, touching its top), which gives the room back.
     */
    @Test
    void aJumpLandingStillSlidingGetsTheBlockPastIt() {
        Blocks w = bridgeAlongZ();
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 20.5, 0, 0, 0.216, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Body jump = BridgeMath.jump(stand, 1, 0, 0, true, 0.13, 0.026, 0.42);
        BridgeMath.Plan p = BridgeMath.plan(jump, w, NOW, 5, 1.5, REACH, 40, 200, true);
        assertNotNull(p);
        assertEquals(BridgeMath.GOOD_MARGIN, BridgeMath.margin(p.flight(), jump, w, p.steps()), 1e-9);
        // the run it laid, with the player sliding out over the last block, still moving
        Blocks with = bridgeAlongZ();
        for (int z = 21; z <= 24; z++) with.add(0, 63, z);
        BridgeMath.Body sliding = new BridgeMath.Body(0.5, 64, 24.9, 0, -0.0784, 0.1, G, HW, BridgeMath.HEIGHT, EYE, 0,
                true, 0.6 * 0.91, 0, 0);
        BridgeMath.Plan pad = BridgeMath.pad(sliding, with, NOW, 1.5, REACH, 200, 2);
        assertNotNull(pad, "the block past the run goes in as the eye passes its face");
        assertEquals(1, pad.steps().size());
        assertEquals(25, pad.first().z());
        assertTrue(pad.first().tick() <= BridgeMath.SPARE_TICKS, "tick " + pad.first().tick());
        Blocks done = bridgeAlongZ();
        for (int z = 21; z <= 25; z++) done.add(0, 63, z);
        assertEquals(BridgeMath.GOOD_MARGIN, BridgeMath.margin(pad.flight(), sliding, done, pad.steps()), 1e-9);
    }

    /** A plain hit (0.4 out) lands closer: fewer blocks than a sprint hit. */
    @Test
    void plainHitNeedsFewerBlocks() {
        BridgeMath.Plan p = BridgeMath.plan(hit(0, 0.4, 0.4), bridge(), NOW, 5, 1.5, REACH, 40, 200);
        assertNotNull(p);
        assertTrue(p.steps().size() <= 3, "blocks: " + p.steps().size());
    }

    /** The camera too slow to get there in time: no plan. */
    @Test
    void tooSlowATurnHasNoPlan() {
        assertNull(BridgeMath.plan(hit(0, 0.4, 0.7), bridge(), (x, y, z, f) -> 30, 4, 1.5, REACH, 40, 200));
        assertNull(BridgeMath.plan(hit(0, 0.4, 0.7), bridge(), (x, y, z, f) -> -1, 4, 1.5, REACH, 40, 200));
    }

    /** Too few blocks allowed for how far out you go: no plan, rather than one that doesn't catch you. */
    @Test
    void tooFewBlocksHasNoPlan() {
        assertNull(BridgeMath.plan(hit(0, 0.4, 0.7), bridge(), NOW, 2, 1.5, REACH, 40, 200));
    }

    /** Every plan's blocks are placed from a face of something there by then, never into the hitbox. */
    @Test
    void plansNeverPlaceIntoTheHitboxAndAlwaysOnSomething() {
        Blocks w = bridge();
        for (double vx = -0.6; vx <= 0.6; vx += 0.15) {
            for (double vz = 0.3; vz <= 0.9; vz += 0.15) {
                BridgeMath.Body b = hit(vx, 0.4, vz);
                BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 4, 1.5, REACH, 40, 200);
                if (p == null) continue;
                Set<Long> there = new HashSet<>(w.solid);
                for (BridgeMath.Step s : p.steps()) {
                    assertTrue(there.contains(BridgeMath.pack(s.sx(), s.sy(), s.sz())), "placed on nothing");
                    int[] o = BridgeMath.FACES[s.face()];
                    assertEquals(s.x(), s.sx() + o[0]);
                    assertEquals(s.y(), s.sy() + o[1]);
                    assertEquals(s.z(), s.sz() + o[2]);
                    assertFalse(BridgeMath.overlaps(p.flight().at(s.tick()), b, s.x(), s.y(), s.z()));
                    there.add(BridgeMath.pack(s.x(), s.y(), s.z()));
                }
                assertTrue(p.flight().fall() < 1.5);
            }
        }
    }

    /**
     * A plain hit off the bridge: the landing must leave you standing on the block once the slide is over, not on its
     * last few hundredths (caught on the corner, you slide off and fall after all).
     */
    @Test
    void landingHoldsAfterTheSlide() {
        BridgeMath.Body b = new BridgeMath.Body(0.5, -40, 0.5, 0, 0.3608, 0.4, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        Blocks w = new Blocks();
        for (int x = -10; x <= 10; x++) w.add(x, -41, 0);
        BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 4, 1.5, REACH, 40, 200);
        assertNotNull(p);
        BridgeMath.Flight f = p.flight();
        double rest = f.at(f.land())[2];
        // the outermost block placed, and the hitbox's near side well inside it at rest
        int far = p.steps().stream().mapToInt(BridgeMath.Step::z).max().orElseThrow();
        assertTrue(rest - HW <= far + 1 - 0.15, "rest " + rest + " outermost " + far);
    }

    /**
     * No lift from the hit: you slide along the bridge and off its edge, nearly straight down. The block goes in under
     * the edge the tick you are off it, while your feet are still level with its top (touching it is allowed).
     */
    @Test
    void slowSlideOffTheEdgeIsCaughtUnderfoot() {
        Blocks w = bridge();
        // on the ground, moving out slowly: off the edge in two ticks
        BridgeMath.Body b = new BridgeMath.Body(0.5, 64, 1.2376, 0, -0.0784, 0.065, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Flight free = BridgeMath.fly(b, w, List.of(), 200);
        assertFalse(free.lands(), "slides off into the void");
        BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 4, 1.5, REACH, 40, 200);
        assertNotNull(p);
        assertEquals(1, p.steps().size());
        BridgeMath.Step s = p.steps().get(0);
        assertEquals(63, s.y());
        assertEquals(1, s.z());
        assertTrue(p.flight().lands());
        assertEquals(64, p.flight().at(p.flight().land())[1], 1e-9);
    }

    /** Walking up to the edge of the bridge: let go, you'd walk off it, but pressing back on the ground stops you. */
    @Test
    void walkingUpToTheEdgeCanStillStop() {
        Blocks w = bridge();
        BridgeMath.Body b = new BridgeMath.Body(0.5, 64, 0.9, 0, -0.0784, 0.215, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        assertFalse(BridgeMath.fly(b, w, List.of(), 200).lands(), "coasting goes off the edge");
        BridgeMath.Flight back = BridgeMath.steerBack(b, w, 200, 0.02, 0.1);
        assertTrue(back.lands(), "pressing back stops on the bridge");
        assertEquals(64, back.at(back.land())[1], 1e-9);
    }

    /** A hop out over the edge, slowly: the air's push is weak, but enough to come back down on the bridge. */
    @Test
    void aSlowHopOverTheEdgeCanStillComeBack() {
        Blocks w = bridge();
        BridgeMath.Body b = new BridgeMath.Body(0.5, 64.42, 1.1, 0, 0.3332, 0.06, G, HW, BridgeMath.HEIGHT, EYE, 0, false,
                0.6 * 0.91, 0, 0);
        assertFalse(BridgeMath.fly(b, w, List.of(), 200).lands(), "drifting on, it misses the bridge");
        assertTrue(BridgeMath.steerBack(b, w, 200, 0.02, 0.1).lands(), "steering back lands on it");
    }

    /** A sprint jump out past the edge is gone: no steering brings it back, so the catch may start. */
    @Test
    void aSprintJumpPastTheEdgeCantComeBack() {
        Blocks w = bridge();
        BridgeMath.Body b = new BridgeMath.Body(0.5, 64.9, 1.6, 0, 0.2, 0.35, G, HW, BridgeMath.HEIGHT, EYE, 0, false,
                0.6 * 0.91, 0, 0);
        assertFalse(BridgeMath.steerBack(b, w, 200, 0.02, 0.1).lands());
        assertNotNull(BridgeMath.plan(b, w, NOW, 4, 1.5, REACH, 40, 200), "but blocks still can");
    }

    /** A knock that only a run one level up can catch: that run is left out, for Auto MLG, not placed too high. */
    @Test
    void aRaisedRunIsLeftOut() {
        assertTrue(BridgeMath.raised(BridgeMath.plan(hit(0, 0.5, 0.7), bridge(), NOW, 5, 1.5, REACH, 40, 200, true), 64),
                "without the take-off height the only run is one level up");
        assertNull(BridgeMath.plan(hit(0, 0.5, 0.7), bridge(), NOW, 5, 1.5, REACH, 40, 200, true, 64),
                "with it, no run is placed above the take-off");
    }

    /** A jump whose keys are let go is planned without the sprint boost: the game stops the sprint before it jumps. */
    @Test
    void aReleasedJumpHasNoSprintBoost() {
        BridgeMath.Body b = new BridgeMath.Body(0.5, 64, 0.5, 0, 0, 0, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Body released = BridgeMath.jump(b, 0, 0, 0, false, 0.216, 0.02, 0.42);
        assertEquals(0, released.vx(), 1e-9);
        assertEquals(0, released.vz(), 1e-9);
        BridgeMath.Body sprint = BridgeMath.jump(b, 0, 0, 0, true, 0.216, 0.026, 0.42);
        assertEquals(0.2, sprint.vz(), 1e-9, "the boost the released jump must not have");
    }

    /**
     * A low knock with no lift slides out nearly level with the bridge: the first blocks go in under the feet and hold
     * the flight up, so the later blocks can be placed after the empty flight has already dropped below them.
     */
    @Test
    void lowKnockIsCaughtWithEarlierBlocksHoldingTheFlightUp() {
        for (double vz : new double[]{0.7, 0.9}) {
            Blocks w = bridge();
            BridgeMath.Body b = hit(0, 0, vz);
            BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 5, 1.5, REACH, 40, 200, true, 64);
            assertNotNull(p, "vz " + vz);
            assertTrue(p.steps().size() >= 2, "vz " + vz + ": steps " + p.steps().size());
            assertTrue(p.flight().lands(), "vz " + vz);
            assertEquals(64, p.flight().at(p.flight().land())[1], 1e-9, "vz " + vz);
            assertTrue(BridgeMath.holds(p.flight(), b, w, p.steps()), "vz " + vz);
        }
    }

    /** The first block may wait for an easier turn, but never at the cost of the catch. */
    @Test
    void theFirstBlockWaitsOnlyWhenTheCatchIsAsGood() {
        Blocks w = bridge();
        BridgeMath.Body b = hit(0, 0.36, 0.4);
        BridgeMath.Plan soon = BridgeMath.plan(b, w, NOW, 6, 1.5, REACH, 40, 200, true, 64);
        assertNotNull(soon);
        int first = soon.first().tick(), landing = soon.flight().land();
        BridgeMath.Plan later = BridgeMath.later(soon, b, w, first + 1, REACH, 200);
        assertNotNull(later, "there is time for one more tick");
        assertEquals(first + 1, later.first().tick());
        assertEquals(soon.steps().size(), later.steps().size());
        assertTrue(BridgeMath.margin(later.flight(), b, w, later.steps())
                >= BridgeMath.margin(soon.flight(), b, w, soon.steps()) - 1e-6);
        assertNull(BridgeMath.later(soon, b, w, landing, REACH, 200), "a block at the landing is too late");
    }

    /** The times the aim moves over a run, each block aimed at as {@link BridgeMath#steadyView} does, and slivers. */
    private static int aims(BridgeMath.Plan p, BridgeMath.Body b) {
        List<BridgeMath.Sight> run = p.steps().stream().map(s -> BridgeMath.sight(p, b, s, s.tick(), REACH)).toList();
        double[] view = BridgeMath.steadyView(run, 0, -0.2, 0.98, 180, false);
        int moves = 0;
        for (int i = 1; i < run.size(); i++) {
            double[] to = BridgeMath.steadyView(run.subList(i, run.size()), view[0], view[1], view[2], 180, false);
            if (to[0] != view[0] || to[1] != view[1] || to[2] != view[2]) moves++;
            assertTrue(BridgeMath.onFace(run.get(i), to[0], to[1], to[2], 0.01), "still on the block's face");
            view = to;
        }
        return moves;
    }

    /** Blocks of a run wait a tick or two for the view instead of the view shifting for each, and catch as well. */
    @Test
    void aRunIsPlacedWithFewerMovesOfTheCamera() {
        Blocks w = bridge();
        int before = 0, after = 0;
        for (double vz = 0.4; vz < 1.15; vz += 0.05) {
            BridgeMath.Body b = hit(0, 0.36, vz);
            BridgeMath.Plan p = BridgeMath.plan(b, w, (x, y, z, face) -> 3, 6, 1.5, REACH, 40, 200, true, 64);
            if (p == null) continue;
            BridgeMath.Plan q = BridgeMath.steady(p, b, w, REACH, 200);
            before += aims(p, b);
            after += aims(q, b);
            assertEquals(p.steps().size(), q.steps().size());
            assertTrue(BridgeMath.holds(q.flight(), b, w, q.steps()), "vz " + vz);
            assertTrue(BridgeMath.slack(q, b) >= BridgeMath.slack(p, b), "vz " + vz);
            int last = q.steps().get(q.steps().size() - 1).tick();
            assertTrue(last == p.steps().get(p.steps().size() - 1).tick() || last <= q.flight().touch() - 1,
                    "a block that waits still goes in before the landing, vz " + vz);
            assertTrue(BridgeMath.margin(q.flight(), b, w, q.steps())
                    >= BridgeMath.margin(p.flight(), b, w, p.steps()) - 1e-3, "vz " + vz);
        }
        assertTrue(after * 5 <= before * 4, "moves " + before + " -> " + after);
    }

    /** A view that is on the face already is left alone, and one that is not goes where the next faces are met too. */
    @Test
    void theViewStaysOnAFaceItAlreadyMeets() {
        BridgeMath.Sight near = new BridgeMath.Sight(0.5, 65.62, 2.6, 0, 63, 1, 3, REACH);
        double len = Math.hypot(2.2, 0.6);
        double[] view = {0, -2.2 / len, -0.6 / len};
        double[] same = BridgeMath.steadyView(List.of(near), view[0], view[1], view[2], 180, false);
        assertTrue(same[0] == view[0] && same[1] == view[1] && same[2] == view[2]);
        double[] overdue = BridgeMath.steadyView(List.of(near), 0, -0.2, -0.98, 180, true);
        assertTrue(BridgeMath.onFace(near, overdue[0], overdue[1], overdue[2], 0.39), "well inside when it is late");
        BridgeMath.Sight next = new BridgeMath.Sight(0.5, 65.62, 3.7, 0, 63, 2, 3, REACH);
        double[] both = BridgeMath.steadyView(List.of(near, next), 0, 0, 1, 180, false);
        assertTrue(BridgeMath.onFace(near, both[0], both[1], both[2], 0.05));
        assertTrue(BridgeMath.onFace(next, both[0], both[1], both[2], 0.05));
    }

    /** Bridging on, the view keeps the yaw straight back along the way and only its pitch follows the blocks. */
    @Test
    void bridgingTheYawStaysOnTheWayBack() {
        for (double from : new double[]{78, 89.5}) {
            double[] view = BridgeMath.direction(180, from);
            for (double x = 0.25; x <= 0.76; x += 0.1) {
                for (double z = 1.1; z <= 1.6; z += 0.05) {
                    BridgeMath.Sight s = new BridgeMath.Sight(x, 65.9, z, 0, 63, 0, 3, REACH);
                    double[] to = BridgeMath.bridgingView(List.of(s), view[0], view[1], view[2], 180, false, 180);
                    assertTrue(BridgeMath.onFace(s, to[0], to[1], to[2], 0.05), "x " + x + " z " + z);
                    assertEquals(0, to[0], 0.002, "the yaw is still 180 at x " + x + " z " + z);
                }
            }
        }
        // off to the side of the block the yaw has to leave the line, and the click still meets the face
        BridgeMath.Sight side = new BridgeMath.Sight(-0.4, 65.9, 1.5, 0, 63, 0, 3, REACH);
        double[] view = BridgeMath.direction(180, 80);
        double[] to = BridgeMath.bridgingView(List.of(side), view[0], view[1], view[2], 180, false, 180);
        assertTrue(BridgeMath.onFace(side, to[0], to[1], to[2], 0.05));
        // with no time for the turn it takes the nearest way, as after a knock
        double[] ahead = BridgeMath.direction(0, 20);
        assertArrayEquals(BridgeMath.steadyView(List.of(side), ahead[0], ahead[1], ahead[2], 5, false),
                BridgeMath.bridgingView(List.of(side), ahead[0], ahead[1], ahead[2], 5, false, 180), 1e-9);
    }

    /** A view that has to move goes for the middle of the face, not the first edge that will do. */
    @Test
    void bridgingAMoveGoesWellOntoTheFace() {
        for (double from : new double[]{60, 70, 89.5}) {
            double[] view = BridgeMath.direction(180, from);
            for (double z = 1.3; z <= 1.7; z += 0.1) {
                BridgeMath.Sight s = new BridgeMath.Sight(0.5, 65.9, z, 0, 63, 0, 3, REACH);
                if (BridgeMath.onFace(s, view[0], view[1], view[2], 0.05)) continue;
                double[] to = BridgeMath.bridgingView(List.of(s), view[0], view[1], view[2], 180, false, 180);
                assertTrue(BridgeMath.onFace(s, to[0], to[1], to[2], 0.25), "from " + from + " z " + z);
            }
        }
    }

    /** What Grim asks of the view it has: whether it meets the block at all, whichever side and within reach. */
    @Test
    void aViewCrossesABlockFromAnySide() {
        double[] down = {0, -1, 0}, back = BridgeMath.direction(180, 80);
        assertTrue(BridgeMath.crosses(0.5, 65.62, 0.5, down, 0, 63, 0, REACH), "its top");
        assertFalse(BridgeMath.crosses(0.5, 65.62, 1.01, down, 0, 63, 0, REACH), "just past its edge");
        assertTrue(BridgeMath.crosses(0.5, 65.62, 1.4, back, 0, 63, 0, REACH), "its side");
        assertFalse(BridgeMath.crosses(0.5, 65.62, 1.9, back, 0, 63, 0, REACH), "under it");
        assertFalse(BridgeMath.crosses(0.5, 65.62, 0.5, new double[]{0, 1, 0}, 0, 63, 0, REACH), "behind the eye");
        assertFalse(BridgeMath.crosses(0.5, 69.62, 0.5, down, 0, 63, 0, REACH), "out of reach");
    }

    /** Bridging, the first block waits for the tick on which the camera, left where it is, meets its face. */
    @Test
    void aBlockWaitsForTheViewThereIs() {
        Blocks w = bridge();
        int stayed = 0;
        for (double z = 0.6; z <= 1.2; z += 0.1) {
            BridgeMath.Body b = sprintJump(z);
            BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 6, 1.5, REACH, 40, 200, true, 64);
            if (p == null) continue;
            for (double pitch = 74; pitch <= 88; pitch += 1) {
                double[] view = BridgeMath.direction(180, pitch);
                BridgeMath.Plan q = BridgeMath.steady(p, b, w, REACH, 200, view, BridgeMath.Onto.STAND);
                assertEquals(p.steps().size(), q.steps().size());
                assertTrue(BridgeMath.holds(q.flight(), b, w, q.steps()), "z " + z + " pitch " + pitch);
                if (!BridgeMath.meets(p, b, view, REACH) && BridgeMath.meets(q, b, view, REACH)) stayed++;
            }
        }
        assertTrue(stayed > 0, "some views only had to be waited for");
    }

    /** Going on, a run ends with the block that is landed on: one more under the feet is the next catch's. */
    @Test
    void blocksThatOnlyWidenTheLandingAreLeftOut() {
        Blocks w = bridge();
        int fewer = 0;
        for (double z = 0.6; z <= 1.2; z += 0.05) {
            BridgeMath.Body b = sprintJump(z);
            BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 6, 1.5, REACH, 40, 200, true, 64);
            if (p == null) continue;
            BridgeMath.Plan q = BridgeMath.needed(p, b, w, REACH, 200, BridgeMath.Onto.JUMP);
            assertEquals(p.steps().subList(0, q.steps().size()), q.steps(), "the same blocks, from the first on");
            assertEquals(64, q.flight().at(q.flight().touch())[1], 1e-9, "still comes down on the bridge, z " + z);
            if (q.steps().size() < p.steps().size()) fewer++;
        }
        assertTrue(fewer > 0);
    }

    /** Someone who jumps on needs to touch down with a foothold, no more; lower than the take-off is a fall. */
    @Test
    void aHopNeedsAFootholdAtTheHeightItLeftFrom() {
        Blocks w = bridge();
        BridgeMath.Body b = sprintJump(-3);
        BridgeMath.Flight f = BridgeMath.fly(b, w, List.of(), 200);
        assertTrue(f.touch() > 0);
        assertTrue(BridgeMath.hops(f, b, w, List.of(), 64));
        assertFalse(BridgeMath.hops(f, b, w, List.of(), 65), "a block lower than it left from");
        BridgeMath.Body off = sprintJump(1.2);
        assertFalse(BridgeMath.hops(BridgeMath.fly(off, w, List.of(), 60), off, w, List.of(), 64), "into the void");
    }

    /** The keys push for as long as they are held: the same up to there, and shorter after. */
    @Test
    void lettingGoOfTheKeysShortensTheHop() {
        Blocks w = bridge();
        BridgeMath.Body b = sprintJump(-3);
        BridgeMath.Flight held = BridgeMath.fly(b, w, List.of(), 200);
        BridgeMath.Flight let = BridgeMath.fly(b.letGoAfter(4), w, List.of(), 200);
        for (int t = 0; t <= 4; t++) assertArrayEquals(held.at(t), let.at(t), 1e-12, "tick " + t);
        assertTrue(let.at(9)[2] < held.at(9)[2], "without the push it falls behind");
        assertArrayEquals(held.at(9), BridgeMath.fly(b.letGoAfter(200), w, List.of(), 200).at(9), 1e-12);
    }

    /** Stopping takes the whole landing, walking on a foothold a move further on than jumping on does. */
    @Test
    void whoStopsNeedsMoreThanWhoGoesOn() {
        Blocks w = bridge();
        int jumpOnly = 0, both = 0;
        for (double z = -4; z <= 1.2; z += 0.02) {
            BridgeMath.Body b = sprintJump(z);
            BridgeMath.Flight f = BridgeMath.fly(b, w, List.of(), 60);
            assertFalse(BridgeMath.goesOn(f, b, w, List.of(), 64, BridgeMath.Onto.STAND));
            boolean walks = BridgeMath.goesOn(f, b, w, List.of(), 64, BridgeMath.Onto.WALK);
            boolean jumps = BridgeMath.goesOn(f, b, w, List.of(), 64, BridgeMath.Onto.JUMP);
            assertTrue(jumps || !walks, "z " + z);
            assertEquals(BridgeMath.hops(f, b, w, List.of(), 64), jumps, "z " + z);
            if (walks) both++;
            else if (jumps) jumpOnly++;
        }
        assertTrue(both > 0 && jumpOnly > 0, both + " and " + jumpOnly);
    }

    /** The server can be a move behind: a side face counts as passed only once the move before was past it. */
    @Test
    void aFaceIsPassedOnlyAMoveLater() {
        Blocks w = bridge();
        BridgeMath.Body b = sprintJump(0.6);
        BridgeMath.Flight f = BridgeMath.fly(b, w, List.of(), 60);
        int past = 0;
        while (f.at(past)[2] < 1) past++;
        BridgeMath.Step south = new BridgeMath.Step(0, 63, 1, 0, 63, 0, 3, past);
        BridgeMath.Plan p = new BridgeMath.Plan(List.of(south), f);
        assertFalse(BridgeMath.wasPast(p, b, south, 0), "the tick it gets past the face");
        assertTrue(BridgeMath.wasPast(p, b, south, 1), "the one after");
        BridgeMath.Step up = new BridgeMath.Step(0, 64, 0, 0, 63, 0, 1, past);
        assertTrue(BridgeMath.wasPast(p, b, up, 0), "a top has no side to be past");
    }

    /** With a bridge still under the landing, a hop needs no block, and the keys are let go of as late as can be. */
    @Test
    void aHopThatComesDownOnTheBridgePlacesNothing() {
        Blocks w = bridge();
        double[] view = BridgeMath.direction(180, 76);
        BridgeMath.Hop h = hop(sprintJump(-3), w, view);
        assertNotNull(h);
        assertNull(h.plan());
    }

    /**
     * A hop out over the void comes down on the bridge again with what it chose, keys and all, for no more work of the
     * camera than holding the keys on would be.
     */
    @Test
    void aHopGoesOnForTheLeastTheCameraCanDo() {
        Blocks w = bridge();
        double[] view = BridgeMath.direction(180, 76);
        int placed = 0;
        for (double z = 0.2; z <= 1.2; z += 0.05) {
            BridgeMath.Body b = sprintJump(z);
            BridgeMath.Hop h = hop(b, w, view);
            if (h == null) continue;
            BridgeMath.Body k = b.letGoAfter(h.keys());
            List<BridgeMath.Step> steps = h.plan() == null ? List.of() : h.plan().steps();
            assertTrue(BridgeMath.goesOn(BridgeMath.fly(k, w, steps, 200), k, w, steps, 64, BridgeMath.Onto.JUMP),
                    "z " + z);
            if (h.plan() == null) continue;
            placed++;
            BridgeMath.Plan held = BridgeMath.plan(b, w, NOW, 3, 1.5, REACH, 14, 40, false, 64);
            if (held == null) continue;
            held = BridgeMath.steady(BridgeMath.needed(held, b, w, REACH, 40, BridgeMath.Onto.JUMP), b, w, REACH, 40,
                    view, BridgeMath.Onto.JUMP);
            if (!BridgeMath.goesOn(held.flight(), b, w, held.steps(), 64, BridgeMath.Onto.JUMP)) continue;
            assertTrue(BridgeMath.effort(h.plan(), k, view, 180, REACH) <= BridgeMath.effort(held, b, view, 180, REACH),
                    "z " + z);
        }
        assertTrue(placed > 0);
    }

    /** A plan followed as made still goes on; pushed off to the side on the way, it has to be made again. */
    @Test
    void aHopIsPlannedAgainOnlyWhenItNoLongerGoesOn() {
        Blocks w = bridge();
        double[] view = BridgeMath.direction(180, 76);
        int seen = 0;
        for (double z = 0.2; z <= 1.2; z += 0.05) {
            BridgeMath.Body b = sprintJump(z);
            BridgeMath.Hop h = hop(b, w, view);
            if (h == null || h.plan() == null) continue;
            seen++;
            BridgeMath.Body k = b.letGoAfter(h.keys());
            assertTrue(restGoesOn(h.plan(), k, w), "z " + z);
            BridgeMath.Body aside = new BridgeMath.Body(b.x() + 1.5, b.y(), b.z(), b.vx(), b.vy(), b.vz(), b.gravity(),
                    b.halfWidth(), b.height(), b.eye(), b.fallSoFar(), b.onGround(), b.groundDrag(), b.ax(), b.az(),
                    h.keys());
            assertFalse(restGoesOn(h.plan(), aside, w), "z " + z);
        }
        assertTrue(seen > 0);
    }

    private static boolean restGoesOn(BridgeMath.Plan p, BridgeMath.Body b, Blocks w) {
        BridgeMath.Plan rest = BridgeMath.rest(p, 0, 0, b, w, 200);
        return BridgeMath.goesOn(rest.flight(), b, w, rest.steps(), 64, BridgeMath.Onto.JUMP);
    }

    /** What is left of a run some ticks on: the same blocks on the same ticks, flown to from where the player is. */
    @Test
    void theRestOfARunStartsFromThePlayer() {
        Blocks w = bridge();
        BridgeMath.Body b = sprintJump(1.2);
        BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 6, 1.5, REACH, 40, 200, true, 64);
        assertNotNull(p);
        assertTrue(p.steps().size() > 1);
        BridgeMath.Body aside = new BridgeMath.Body(b.x() + 0.2, b.y(), b.z(), b.vx(), b.vy(), b.vz(), b.gravity(),
                b.halfWidth(), b.height(), b.eye(), b.fallSoFar(), b.onGround(), b.groundDrag(), b.ax(), b.az());
        BridgeMath.Plan rest = BridgeMath.rest(p, 1, 2, aside, w, 200);
        assertEquals(p.steps().size() - 1, rest.steps().size());
        BridgeMath.Step was = p.steps().get(1);
        assertEquals(was.at(Math.max(0, was.tick() - 2)), rest.first());
        assertEquals(0.7, rest.flight().at(0)[0], 1e-9);
    }

    private static BridgeMath.Hop hop(BridgeMath.Body b, Blocks w, double[] view) {
        return BridgeMath.hop(b, w, NOW, 3, 1.5, REACH, 14, 40, 64, BridgeMath.Onto.JUMP, view, 180);
    }

    /** A turn that came out a little off gets more time only while the feet are still two ticks from the ground. */
    @Test
    void aBlockIsPutOffOnlyWithTimeLeft() {
        Blocks w = bridge();
        int put = 0;
        for (double z = 0.6; z <= 1.2; z += 0.05) {
            BridgeMath.Body b = sprintJump(z);
            BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 6, 1.5, REACH, 40, 200, true, 64);
            if (p == null) continue;
            p = BridgeMath.needed(p, b, w, REACH, 200, BridgeMath.Onto.JUMP);
            int last = p.steps().size() - 1, touch = p.flight().touch();
            assertNull(BridgeMath.putOff(p, b, last, touch - 1, REACH), "too close to the landing, z " + z);
            BridgeMath.Plan later = BridgeMath.putOff(p, b, last, touch - 2, REACH);
            if (later == null) continue;
            put++;
            assertEquals(touch - 2, later.steps().get(last).tick());
            assertEquals(p.steps().subList(0, last), later.steps().subList(0, last), "the blocks before it stay");
        }
        assertTrue(put > 0);
    }

    /**
     * Nearly over the face and not quite in line with its middle, straight back still meets it: aiming at the middle
     * from there swung the yaw by 45 degrees and more for a few hundredths of a block.
     */
    @Test
    void bridgingNearlyOverTheFaceDoesNotSwingTheYaw() {
        for (boolean late : new boolean[]{false, true}) {
            double[] view = BridgeMath.direction(180, 89.5);
            for (double x = 0.14; x <= 0.87; x += 0.06) {
                for (double z = 1.03; z <= 1.3; z += 0.01) {
                    BridgeMath.Sight s = new BridgeMath.Sight(x, 65.74, z, 0, 63, 0, 3, REACH);
                    double[] to = BridgeMath.bridgingView(List.of(s), view[0], view[1], view[2], 180, late, 180);
                    assertTrue(BridgeMath.onFace(s, to[0], to[1], to[2], 0.05), "x " + x + " z " + z);
                    assertEquals(0, to[0], 0.002, "the yaw is still 180 at x " + x + " z " + z + " late " + late);
                }
                // just past its side, the yaw leaves the line for its nearest part only
                BridgeMath.Sight past = new BridgeMath.Sight(0.02, 65.74, 1.15, 0, 63, 0, 3, REACH);
                double[] to = BridgeMath.bridgingView(List.of(past), view[0], view[1], view[2], 180, late, 180);
                assertTrue(BridgeMath.onFace(past, to[0], to[1], to[2], 0.05));
                assertTrue(Math.toDegrees(Math.atan2(to[0], -to[2])) < 36, "late " + late);
            }
        }
    }

    /**
     * Over a pit with a floor, a block that goes in too late to be stood on still "lands", 150 blocks down with plenty
     * of room: letting the camera take its time must not trade a tight catch for that.
     */
    @Test
    void waitingNeverTradesACatchForTheFloorOfThePit() {
        BridgeMath.World pit = pit(100, -57);
        for (double z = 0.5; z < 1.6; z += 0.05) {
            BridgeMath.Body b = new BridgeMath.Body(0.29, 102.024, z, 0, -0.2277, 0.2599, 0.08, 0.3, 1.8, 1.62, 0.23,
                    false, 0.546, 0, 0);
            BridgeMath.Plan p = BridgeMath.plan(b, pit, NOW, 6, 4, REACH, 30, 120, true, 101);
            if (p == null) continue;
            for (int tick = p.steps().get(0).tick(); tick < 14; tick++) {
                BridgeMath.Plan q = BridgeMath.later(p, b, pit, tick, REACH, 120);
                if (q != null) assertTrue(q.flight().fall() < 4, "z " + z + " tick " + tick + ": " + q);
            }
            assertTrue(BridgeMath.steady(p, b, pit, REACH, 120).flight().fall() < 4, "z " + z);
        }
    }

    /** A platform of blocks at {@code top} up to z 1, and a floor of blocks at {@code bottom} under everything. */
    private static BridgeMath.World pit(int top, int bottom) {
        return new BridgeMath.World() {
            private boolean solid(int x, int y, int z) {
                return y == top && z <= 0 && Math.abs(x) <= 1 || y == bottom;
            }

            @Override
            public boolean empty(int x, int y, int z) {
                return !solid(x, y, z);
            }

            @Override
            public boolean support(int x, int y, int z) {
                return solid(x, y, z);
            }

            @Override
            public double floor(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
                if (fromY >= top + 1 - 1.0E-6 && toY <= top + 1 && minZ < 1 && minX < 2 && maxX > -1) return top + 1;
                return toY <= bottom + 1 && fromY >= bottom + 1 - 1.0E-6 ? bottom + 1 : Double.NEGATIVE_INFINITY;
            }

            @Override
            public double bottom() {
                return -65;
            }
        };
    }

    /** On the far side of a gap only the near edge of a face can be clicked at first: that is where the view goes. */
    @Test
    void aimsAtThePartOfAFaceThatCanBeReached() {
        BridgeMath.Sight far = new BridgeMath.Sight(-13.52, 103.64, 10.6, -14, 100, 14, 2, 4.5);
        for (double[] from : new double[][]{{0, -1, 0}, {0, 0, 1}, {0.6, -0.64, -0.48}}) {
            for (boolean late : new boolean[]{false, true}) {
                for (double[] to : new double[][]{
                        BridgeMath.steadyView(List.of(far), from[0], from[1], from[2], 180, late),
                        BridgeMath.bridgingView(List.of(far), from[0], from[1], from[2], 180, late, -135)}) {
                    assertTrue(BridgeMath.onFace(far, to[0], to[1], to[2], 0.05), Arrays.toString(to) + late);
                }
            }
        }
    }

    /** A landing deep enough to kill counts as the void; mid-bridge half of that does, and a launch never does. */
    @Test
    void aDeadlyLandingCountsAsTheVoid() {
        double deadly = 23; // 20 health and the 3 blocks that don't hurt
        assertTrue(BridgeMath.deepDrop(101, -40, deadly, 6, false), "a floor 141 blocks down");
        assertFalse(BridgeMath.deepDrop(101, 81, deadly, 6, false), "20 down can be survived");
        assertTrue(BridgeMath.deepDrop(101, 81, deadly, 6, true), "but not halfway over a bridge");
        assertFalse(BridgeMath.deepDrop(101, 93, deadly, 6, true), "jumping down onto land 8 below is fine");
        assertFalse(BridgeMath.deepDrop(64, 60, 4, 6, false), "never less than Min fall");
        assertFalse(BridgeMath.deepDrop(64, 64, deadly, 6, true), "launched up and back down on the same ground");
        assertFalse(BridgeMath.deepDrop(Double.NaN, -40, deadly, 6, true), "no take-off");
    }

    /** A far knock that needs five blocks is timed against the blocks before each step, not the empty flight. */
    @Test
    void farKnockWithLiftIsCaughtWithFiveBlocks() {
        Blocks w = bridge();
        BridgeMath.Body b = hit(0, 0.4, 1.0);
        BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 5, 1.5, REACH, 40, 200, true, 64);
        assertNotNull(p);
        assertEquals(5, p.steps().size());
        assertTrue(p.flight().lands());
        assertTrue(BridgeMath.holds(p.flight(), b, w, p.steps()));
    }

    /** With six blocks allowed, a Knockback II hit (1.2 out, 0.4 up) six blocks from the bridge is caught too. */
    @Test
    void aKnockTwoHitSixBlocksOutIsCaughtWithSixBlocks() {
        BridgeMath.Plan p = BridgeMath.plan(hit(0, 0.4, 1.2), bridge(), NOW, 6, 1.5, REACH, 40, 200, true, 64);
        assertNotNull(p);
        assertEquals(6, p.steps().size());
        assertTrue(p.flight().lands());
    }

    /** A block formation far along the flight can be used as the support, not only the bridge the hit came from. */
    @Test
    void aFormationFarFromTheBridgeCanBeUsed() {
        Blocks w = bridge().add(0, 63, 8);
        BridgeMath.Body b = hit(0, 0.4, 1.4);
        BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 1, 1.5, REACH, 30, 200, true, 64);
        assertNotNull(p);
        assertEquals(1, p.steps().size());
        BridgeMath.Step s = p.first();
        assertEquals(0, s.x());
        assertEquals(63, s.y());
        assertEquals(7, s.z());
        assertEquals(0, s.sx());
        assertEquals(63, s.sy());
        assertEquals(8, s.sz());
        assertTrue(p.flight().lands());
        assertEquals(64, p.flight().at(p.flight().land())[1], 1e-9);
    }

    /** Every shortest route from a support to a cell is returned: three cells out, a corner has three such routes. */
    @Test
    void runsTryEveryShortestRoute() {
        Blocks w = new Blocks().add(0, 63, 0);
        List<List<int[]>> runs = BridgeMath.runs(w, 1, 63, 2, 3);
        assertEquals(3, runs.size());
        Set<List<Long>> paths = new HashSet<>();
        for (List<int[]> run : runs) {
            assertEquals(3, run.size());
            List<Long> cells = new ArrayList<>();
            for (int i = 0; i < run.size(); i++) {
                int[] c = run.get(i);
                cells.add(BridgeMath.pack(c[0], c[1], c[2]));
                if (i == 0) {
                    assertEquals(0, c[3]);
                    assertEquals(63, c[4]);
                    assertEquals(0, c[5]);
                } else {
                    int[] prev = run.get(i - 1);
                    assertEquals(prev[0], c[3]);
                    assertEquals(prev[1], c[4]);
                    assertEquals(prev[2], c[5]);
                }
            }
            paths.add(cells);
        }
        assertEquals(3, paths.size());
    }

    /** Cells pack and unpack, negative coordinates too. */
    @Test
    void packingRoundTrips() {
        int[][] cells = {{0, 0, 0}, {-1, -64, -1}, {29_999_999, 319, -29_999_999}, {-12345, 2000, 678}};
        for (int[] c : cells) {
            long p = BridgeMath.pack(c[0], c[1], c[2]);
            assertEquals(c[0], BridgeMath.unpackX(p));
            assertEquals(c[1], BridgeMath.unpackY(p));
            assertEquals(c[2], BridgeMath.unpackZ(p));
        }
    }

    @Test
    void turnTicksFollowsTheMouseEase() {
        // already on the face: no turn
        assertEquals(0, BridgeMath.turnTicks(2, 3, 30, 300, 2400));
        // the old glide (ease 14) closes half the gap a tick: a 73 degree look down took four ticks in game
        assertEquals(4, BridgeMath.turnTicks(73, 3, 14, 300, 2400));
        // the catch's flick (ease 30) closes 78% a tick: two
        assertEquals(2, BridgeMath.turnTicks(73, 3, 30, 300, 2400));
        // the top speed caps a long turn: 180 degrees at 600 a second is at least six ticks
        assertTrue(BridgeMath.turnTicks(180, 3, 30, 60, 600) >= 6);
        // the bottom speed finishes a small one: 5 degrees at 300 a second is one tick
        assertEquals(1, BridgeMath.turnTicks(5, 3, 1, 300, 2400));
    }

    @Test
    void nearestOnFaceTakesTheShortestTurn() {
        // looking down past the top edge of a south face (z = 1 plane of the block at 0,0,0): kept just inside it
        double[] at = BridgeMath.nearestOnFace(0.5, 3, 3, 0, -1, -1, 0, 0, 0, 3, 0.2);
        assertEquals(1.0, at[2], 1e-9);
        assertEquals(0.8, at[1], 1e-9);
        assertEquals(0.5, at[0], 1e-9);
        // a ray that meets the face inside its edges stays where it is
        at = BridgeMath.nearestOnFace(0.3, 0.4, 3, 0, 0, -1, 0, 0, 0, 3, 0.2);
        assertEquals(0.3, at[0], 1e-9);
        assertEquals(0.4, at[1], 1e-9);
        // a ray going away from the face, or along it: the middle
        at = BridgeMath.nearestOnFace(0.5, 0.5, 3, 0, 0, 1, 0, 0, 0, 3, 0.2);
        assertEquals(0.5, at[1], 1e-9);
        at = BridgeMath.nearestOnFace(0.5, 0.5, 3, 1, 0, 0, 0, 0, 0, 3, 0.2);
        assertEquals(1.0, at[2], 1e-9);
    }

    /**
     * A walk off a block with a floor exactly Min fall below is a fall of Min fall all the way down: the fall so far
     * (the game's fallDistance) plus the rest of the forecast must not drop under it by rounding, and the bridge
     * guard must count a floor at exactly that depth. On the rig the catch called such a fall safe one tick into it,
     * and the bridge guard let the player walk off the end of the new run.
     */
    @Test
    void aFallOfExactlyMinFallStaysOne() {
        Blocks w = new Blocks().add(0, 57, 0); // the floor's top at 58: six below a player standing at 64
        // the first air tick off the block at 64: 0.0784 down already, counted in fallDistance
        double y = 64 - 0.0784000015258789;
        BridgeMath.Body b = new BridgeMath.Body(0.5, y, 0.5, 0, -0.1552, 0, G, HW, BridgeMath.HEIGHT, EYE,
                64 - y, false, BridgeMath.AIR_DRAG, 0, 0);
        BridgeMath.Flight f = BridgeMath.fly(b, w, List.of(), 60);
        assertTrue(f.lands());
        assertEquals(6, f.fall(), 1e-6);
        assertTrue(BridgeMath.fallsFar(f.fall(), 6));
        assertTrue(BridgeMath.fallsFar(6 - 1e-9, 6));
        assertFalse(BridgeMath.fallsFar(5.9, 6));
        // the edge test is vanilla's, where a floor at exactly the depth holds you: the bridge guard asks it for Min
        // fall less the slack, so that the same floor is a drop to keep off
        assertFalse(Edges.drops(58, 64, 6));
        assertTrue(Edges.drops(58, 64, 6 - BridgeMath.FALL_SLACK));
        assertTrue(Edges.drops(Double.NEGATIVE_INFINITY, 64, 6));
        assertFalse(Edges.drops(58.5, 64, 6 - BridgeMath.FALL_SLACK));
    }
}
