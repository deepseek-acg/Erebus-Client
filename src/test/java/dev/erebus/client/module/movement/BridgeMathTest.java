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
     * A sprint hit (0.7 out, 0.4 up) takes you about 3.8 blocks out before you are back down at the bridge's height: three
     * blocks out from the bridge, each once you are past the face it goes on, catch you before you fall.
     */
    @Test
    void sprintHitIsCaughtByExtendingTheBridge() {
        Blocks w = bridge();
        BridgeMath.Body b = hit(0, 0.4, 0.7);
        BridgeMath.Plan p = BridgeMath.plan(b, w, NOW, 4, 1.5, REACH, 40, 200);
        assertNotNull(p);
        assertEquals(3, p.steps().size());
        for (BridgeMath.Step s : p.steps()) {
            assertEquals(0, s.x());
            assertTrue(s.y() == 63 || s.y() == 64, "y " + s.y());
            // the eye is on the outer side of the face when it is clicked
            assertTrue(BridgeMath.reaches(p.flight().at(s.tick()), b, s, REACH));
        }
        assertTrue(p.flight().lands());
        assertTrue(p.flight().fall() < 1.5);
        assertTrue(p.flight().land() > p.steps().get(2).tick());
        // staying at the bridge's height works too, the last block once you are past z 3
        BridgeMath.Plan level = BridgeMath.plan(b, new Blocks() {
            { solid.addAll(w.solid); }

            @Override
            public boolean empty(int x, int y, int z) {
                return y == 63 && super.empty(x, y, z);
            }
        }, NOW, 4, 1.5, REACH, 40, 200);
        assertNotNull(level);
        assertEquals(3, level.steps().size());
        for (int j = 0; j < 3; j++) {
            BridgeMath.Step s = level.steps().get(j);
            assertEquals(j + 1, s.z());
            assertEquals(3, s.face()); // south, on the one before
            assertTrue(level.flight().at(s.tick())[2] > s.sz() + 1);
        }
        assertEquals(64, level.flight().at(level.flight().land())[1], 1e-9);
    }

    /**
     * A Knockback I hit (0.7 out) comes to rest 0.12 past the end of the third block: held by the 0.15 that must be over
     * it, but nothing to spare. With a spare block it places a fourth past it, in the first ticks of the slide (the eye only
     * gets past the third block's outer face then), and comes to rest with room to spare.
     */
    @Test
    void aLandingOnTheEdgeGetsASpareBlock() {
        Blocks w = bridge();
        BridgeMath.Body b = hit(0, 0.4, 0.7);
        BridgeMath.Plan tight = BridgeMath.plan(b, w, NOW, 4, 1.5, REACH, 40, 200, false);
        assertNotNull(tight);
        assertEquals(3, tight.steps().size());
        assertTrue(BridgeMath.margin(tight.flight(), b, w, tight.steps()) < BridgeMath.MARGIN);
        BridgeMath.Plan spare = BridgeMath.plan(b, w, NOW, 4, 1.5, REACH, 40, 200, true);
        assertNotNull(spare);
        assertEquals(4, spare.steps().size());
        assertEquals(BridgeMath.MARGIN, BridgeMath.margin(spare.flight(), b, w, spare.steps()), 1e-9);
        BridgeMath.Step extra = spare.steps().get(3);
        assertEquals(4, extra.z());
        assertEquals(63, extra.y());
        assertTrue(extra.tick() <= spare.flight().touch() + BridgeMath.SPARE_TICKS);
        // the first three are the same run, at the same ticks
        assertEquals(tight.steps(), spare.steps().subList(0, 3));
        // never into the hitbox where the player is when it goes in
        assertFalse(BridgeMath.inside(spare.flight().at(extra.tick()), b, extra));
    }

    /** No room for a spare under Max blocks, or none needed: the shortest run as before. */
    @Test
    void noSpareBlockPastMaxBlocksOrWhereThereIsRoom() {
        Blocks w = bridge();
        assertEquals(3, BridgeMath.plan(hit(0, 0.4, 0.7), w, NOW, 3, 1.5, REACH, 40, 200, true).steps().size());
        BridgeMath.Body plain = hit(0, 0.4, 0.4);
        BridgeMath.Plan p = BridgeMath.plan(plain, w, NOW, 4, 1.5, REACH, 40, 200, true);
        assertEquals(BridgeMath.plan(plain, w, NOW, 4, 1.5, REACH, 40, 200, false).steps(), p.steps());
        assertEquals(BridgeMath.MARGIN, BridgeMath.margin(p.flight(), plain, w, p.steps()), 1e-9);
    }

    /** With the run already down and the player sliding to the edge of it, the spare block comes on its own. */
    @Test
    void aRunThatIsDownGetsItsSpareBlock() {
        Blocks w = bridge().add(0, 63, 1).add(0, 63, 2).add(0, 63, 3);
        // just touched down on the third block, sliding outwards (from the Knockback I flight)
        BridgeMath.Body b = new BridgeMath.Body(0.5, 64, 3.79, 0, -0.0784, 0.149, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Plan pad = BridgeMath.pad(b, w, NOW, 1.5, REACH, 200);
        assertNotNull(pad);
        assertEquals(1, pad.steps().size());
        assertEquals(4, pad.first().z());
        // the tick the eye is past the third block's outer face, sliding slowly now: the click goes now
        BridgeMath.Body edge = new BridgeMath.Body(0.5, 64, 4.023, 0, -0.0784, 0.0444, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        BridgeMath.Plan now = BridgeMath.pad(edge, w, NOW, 1.5, REACH, 200);
        assertNotNull(now);
        assertEquals(0, now.first().tick());
        // already standing in the middle of a block: nothing more
        BridgeMath.Body still = new BridgeMath.Body(0.5, 64, 2.5, 0, -0.0784, 0, G, HW, BridgeMath.HEIGHT, EYE, 0, true,
                0.6 * 0.91, 0, 0);
        assertNull(BridgeMath.pad(still, w, NOW, 1.5, REACH, 200));
    }

    /** A plain hit (0.4 out) lands closer: fewer blocks. */
    @Test
    void plainHitNeedsFewerBlocks() {
        BridgeMath.Plan p = BridgeMath.plan(hit(0, 0.4, 0.4), bridge(), NOW, 4, 1.5, REACH, 40, 200);
        assertNotNull(p);
        assertTrue(p.steps().size() <= 2, "blocks: " + p.steps().size());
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
