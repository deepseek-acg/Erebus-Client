package dev.erebus.client.module.movement;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    /** In the air the flight is Auto Clutch's, and over nothing it never lands. */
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
     * A Knockback I hit (0.7 out) comes to rest 0.12 past the end of the third block: held by the 0.15 that must be over
     * it, but nothing to spare. With a fourth block allowed, the plan finds a run one level up (on the bridge's top,
     * then out) that catches earlier and comes to rest with {@link BridgeMath#GOOD_MARGIN}; with only three, it has to
     * take the level run that ends on the edge.
     */
    @Test
    void aRunThatWouldEndOnTheEdgeGetsABlockWithRoom() {
        Blocks w = bridge();
        BridgeMath.Body b = hit(0, 0.4, 0.7);
        BridgeMath.Plan tight = BridgeMath.plan(b, w, NOW, 3, 1.5, REACH, 40, 200, false);
        assertNotNull(tight);
        assertEquals(3, tight.steps().size());
        double before = BridgeMath.margin(tight.flight(), b, w, tight.steps());
        assertTrue(before < BridgeMath.GOOD_MARGIN - 0.05, "margin " + before);
        BridgeMath.Plan room = BridgeMath.plan(b, w, NOW, 4, 1.5, REACH, 40, 200, true);
        assertNotNull(room);
        assertEquals(4, room.steps().size());
        assertEquals(BridgeMath.GOOD_MARGIN, BridgeMath.margin(room.flight(), b, w, room.steps()), 1e-9);
        // the run starts on the bridge's top and goes out one level up, so the feet come down on it early
        for (BridgeMath.Step s : room.steps()) assertEquals(64, s.y());
        assertEquals(3, room.steps().get(3).z());
        for (BridgeMath.Step s : room.steps()) {
            assertTrue(BridgeMath.reaches(room.flight().at(s.tick()), b, s, REACH));
            assertFalse(BridgeMath.inside(room.flight().at(s.tick()), b, s));
            assertTrue(s.tick() <= room.flight().land(), "tick " + s.tick());
        }
        assertTrue(room.flight().land() > room.steps().get(3).tick());
        // the whole hitbox is on the block at rest: 3.38 to 3.98 on the block from 3 to 4. Its leading edge is only
        // 0.02 from the far edge, so the bridge guard, not the room, is what keeps the player on it there.
        double rest = room.flight().at(room.flight().land())[2];
        assertTrue(rest - b.halfWidth() > 3.0, "rest " + rest);
        assertTrue(rest + b.halfWidth() < 4.0, "rest " + rest);
    }

    /** One tick of {@link BridgeMath#fly} from a body: the body at the next tick. */
    private static BridgeMath.Body next(BridgeMath.Body b, BridgeMath.World w) {
        double x = b.x(), y = b.y(), z = b.z(), vx = b.vx(), vy = b.vy(), vz = b.vz();
        double hw = b.halfWidth();
        double drag = b.onGround() ? b.groundDrag() : BridgeMath.AIR_DRAG;
        if (!b.onGround()) {
            vx += b.ax();
            vz += b.az();
        }
        double ny = y + vy;
        boolean down = false;
        if (vy < 0) {
            double top = w.floor(x - hw, z - hw, x + hw, z + hw, y, ny);
            if (top != Double.NEGATIVE_INFINITY && top >= ny) {
                ny = top;
                vy = 0;
                down = true;
            }
        }
        x += vx;
        y = ny;
        z += vz;
        vx *= drag;
        vz *= drag;
        vy = (vy - b.gravity()) * BridgeMath.DRAG;
        return new BridgeMath.Body(x, y, z, vx, vy, vz, b.gravity(), b.halfWidth(), b.height(), b.eye(), 0, down,
                b.groundDrag(), b.ax(), b.az());
    }

    /**
     * A slow first turn: by the time the camera is on the raised run the player is below it, and only a run at the
     * bridge's level still catches. A plan again from the air finds it; keeping the raised run and giving up when it
     * is too late is a fall to death after one or two blocks, which is what the module did.
     */
    @Test
    void aSlowFirstTurnStillCatchesOnALevelRun() {
        Blocks w = bridge();
        BridgeMath.Body hit = hit(0, 0.4, 0.7);
        BridgeMath.Plan raised = BridgeMath.plan(hit, w, NOW, 5, 1.5, REACH, 40, 200, true);
        assertNotNull(raised);
        assertEquals(4, raised.steps().size());
        // the first click comes five ticks after the hit: the raised run is behind and above the player
        BridgeMath.Body late = hit;
        for (int i = 0; i < 5; i++) late = next(late, w);
        // the camera still needs two ticks to get onto the bridge's side
        BridgeMath.Plan level = BridgeMath.plan(late, w, (x, y, z, f) -> 2, 5, 1.5, REACH, 40, 200, true);
        assertNotNull(level, "a run at the bridge's level still catches");
        for (BridgeMath.Step s : level.steps()) assertEquals(63, s.y());
        assertTrue(level.flight().lands());
        assertTrue(BridgeMath.holds(level.flight(), late, w, level.steps()));
        assertTrue(level.flight().fall() < 1.5);
    }

    /**
     * A click that comes late does not throw the run away: the rest of it is timed again from where the player really
     * is, with the same cells, and still catches. This is the other half of the case the module gave up on (and fell)
     * before.
     */
    @Test
    void theRestOfARunIsRetimedWhenAClickComesLate() {
        Blocks w = bridge();
        BridgeMath.Body b = hit(0, 0.4, 0.7);
        BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 5, 1.5, REACH, 40, 200, true);
        assertNotNull(p);
        assertEquals(4, p.steps().size());
        // the camera needs a tick to get onto the first face: the same run, timed again, still catches
        BridgeMath.Plan again = BridgeMath.retime(b, w, (x, y, z, face) -> 1, p.steps(), 0, REACH, 200);
        assertNotNull(again, "the run is still placeable a tick later");
        assertEquals(4, again.steps().size());
        for (int i = 0; i < again.steps().size(); i++) {
            // the same cells and faces as the run first planned, only new ticks
            assertEquals(p.steps().get(i).x(), again.steps().get(i).x());
            assertEquals(p.steps().get(i).y(), again.steps().get(i).y());
            assertEquals(p.steps().get(i).z(), again.steps().get(i).z());
            assertEquals(p.steps().get(i).face(), again.steps().get(i).face());
        }
        assertTrue(again.flight().lands());
        assertTrue(BridgeMath.holds(again.flight(), b, w, again.steps()));
        assertTrue(again.flight().fall() < 1.5);
        // a player already below the rest of the run cannot have it timed again
        BridgeMath.Body below = new BridgeMath.Body(0.5, 61, 1.5, 0, -1, 0, G, HW, BridgeMath.HEIGHT, EYE, 0, false,
                0.6 * 0.91, 0, 0);
        assertNull(BridgeMath.retime(below, w, NOW, p.steps(), 1, REACH, 200));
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
     * A jump flies over the blocks instead of onto them: it lands with less than {@link BridgeMath#GOOD_MARGIN}, because
     * a block can only be placed once the eye is past its face and the jump crosses the last face only as it lands. The
     * block past the run still goes in while the player slides out over it (the hitbox is above the cell, touching its
     * top), which gives the room back.
     */
    @Test
    void aJumpLandingStillSlidingGetsTheBlockPastIt() {
        Blocks w = bridgeAlongZ();
        BridgeMath.Body stand = new BridgeMath.Body(0.5, 64, 20.5, 0, 0, 0.216, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Body jump = BridgeMath.jump(stand, 1, 0, 0, true, 0.13, 0.026, 0.42);
        BridgeMath.Plan p = BridgeMath.plan(jump, w, NOW, 5, 1.5, REACH, 40, 200, true);
        assertNotNull(p);
        double over = BridgeMath.margin(p.flight(), jump, w, p.steps());
        assertTrue(over < BridgeMath.GOOD_MARGIN, "the jump overflies the run: margin " + over);
        // the run it laid, with the player sliding out over the last block, still moving
        Blocks with = bridgeAlongZ();
        for (BridgeMath.Step s : p.steps()) with.add(s.x(), s.y(), s.z());
        BridgeMath.Body sliding = new BridgeMath.Body(0.5, 64, 24.9, 0, -0.0784, 0.1, G, HW, BridgeMath.HEIGHT, EYE, 0,
                true, 0.6 * 0.91, 0, 0);
        BridgeMath.Plan pad = BridgeMath.pad(sliding, with, NOW, 1.5, REACH, 200, 2);
        assertNotNull(pad, "the block past the run goes in as the eye passes its face");
        assertEquals(1, pad.steps().size());
        assertEquals(25, pad.first().z());
        assertTrue(pad.first().tick() <= BridgeMath.SPARE_TICKS, "tick " + pad.first().tick());
        Blocks done = bridgeAlongZ();
        for (BridgeMath.Step s : p.steps()) done.add(s.x(), s.y(), s.z());
        done.add(0, 63, 25);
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
}
