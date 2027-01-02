package dev.erebus.client.module.movement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClutchMathTest {
    private static final double G = 0.08;
    private static final double HW = 0.3;
    private static final double REACH = 4.5;
    /** Flat ground whose top is at y 0. */
    private static final ClutchMath.Floor GROUND = (minX, minZ, maxX, maxZ, fromY, toY) -> fromY >= 0 ? 0 : Double.NEGATIVE_INFINITY;

    /** A drop from rest counts exactly its height, the landing step included. */
    @Test
    void dropCountsItsHeight() {
        ClutchMath.Landing l = ClutchMath.land(0.5, 20, 0.5, 0, 0, 0, G, HW, 0, 0, 0, GROUND, 200);
        assertNotNull(l);
        assertEquals(0, l.y(), 1e-9);
        assertEquals(20, l.fall(), 1e-9);
        // vanilla free fall from rest covers 20 blocks in 25 ticks (19.0 after 24)
        assertEquals(25, l.tick());
        assertEquals(l.tick() + 1, l.path().length);
    }

    /** What was already fallen adds on, and nothing below means no landing. */
    @Test
    void fallSoFarAddsAndVoidNeverLands() {
        ClutchMath.Landing l = ClutchMath.land(0, 5, 0, 0, -1, 0, G, HW, 12, 0, 0, GROUND, 200);
        assertNotNull(l);
        assertEquals(17, l.fall(), 1e-9);
        assertNull(ClutchMath.land(0, 5, 0, 0, -1, 0, G, HW, 0, 0, 0, ClutchMath.Floor.NONE, 200));
    }

    /**
     * A stair block has a full-width lower half and an upper step over only part of it. On the lower half the block's
     * highest point is above the feet, but the lower step is still floor under the footprint.
     */
    @Test
    void aStairHoldsTheFootprintOnItsLowerHalf() {
        java.util.List<double[]> stair = java.util.List.of(
                new double[]{10, 63, 10, 11, 63.5, 11},
                new double[]{10, 63.5, 10, 11, 64, 10.5});
        // over the lower half only (z 10.6..11), feet at 63.5
        assertEquals(63.5, ClutchMath.shapeTop(stair, 10.2, 10.6, 10.8, 11.0, 63.5), 1e-9);
        // over the upper step with the feet at 64: its top counts
        assertEquals(64, ClutchMath.shapeTop(stair, 10.2, 10.0, 10.8, 10.4, 64), 1e-9);
        // over the upper step with the feet still at 63.5: only the lower half is floor there
        assertEquals(63.5, ClutchMath.shapeTop(stair, 10.2, 10.0, 10.8, 10.4, 63.5), 1e-9);
        // a footprint beside the block, or feet below the stair, has no floor from it
        assertEquals(Double.NEGATIVE_INFINITY, ClutchMath.shapeTop(stair, 11.1, 10.6, 11.7, 11.0, 63.5));
        assertEquals(Double.NEGATIVE_INFINITY, ClutchMath.shapeTop(stair, 10.2, 10.6, 10.8, 11.0, 63.4));
        // the shared floor lookup finds the stair block at its own layer and returns the lower step's top
        assertEquals(63.5, ClutchMath.shapeFloor((x, y, z, fx0, fz0, fx1, fz1, fromY) ->
                x == 10 && z == 10 && y == 63 ? ClutchMath.shapeTop(stair, fx0, fz0, fx1, fz1, fromY)
                        : Double.NEGATIVE_INFINITY, 10.2, 10.6, 10.8, 11.0, 63.5, 60), 1e-9);
    }

    /** Rising first counts nothing until the way down. */
    @Test
    void jumpCountsOnlyTheWayDown() {
        ClutchMath.Landing l = ClutchMath.land(0, 0.0001, 0, 0, 0.42, 0, G, HW, 0, 0, 0, GROUND, 200);
        assertNotNull(l);
        // a jump peaks about 1.25 up
        assertTrue(l.fall() > 1.2 && l.fall() < 1.3, "fall " + l.fall());
    }

    /** A held key speeds the drift up towards what the air lets it have; let go, the drift dies away. */
    @Test
    void aHeldKeyCarriesTheFallAlong() {
        double push = 0.02548;
        ClutchMath.Landing held = ClutchMath.land(0, 20, 0, 0, 0, 0, G, HW, 0, push, 0, GROUND, 200);
        ClutchMath.Landing loose = ClutchMath.land(0, 20, 0, 0.29, 0, 0, G, HW, 0, 0, 0, GROUND, 200);
        double way = 0;
        for (int n = 1; n <= held.tick(); n++) way += push * (1 - Math.pow(0.91, n)) / 0.09;
        assertEquals(way, held.x(), 1e-6);
        assertEquals(push, held.at(1)[0], 1e-9, "the key pushes in the first tick already");
        assertTrue(loose.x() < 3.3, "loose " + loose.x()); // 0.29 / (1 - 0.91) at most
    }

    @Test
    void rawDamageFollowsVanilla() {
        assertEquals(17, ClutchMath.rawDamage(20, 3, 1, 1));
        assertEquals(0, ClutchMath.rawDamage(3, 3, 1, 1)); // exactly the safe distance
        assertEquals(1, ClutchMath.rawDamage(4, 3, 1, 1));
        assertEquals(3, ClutchMath.rawDamage(20, 3, 0.2, 1)); // hay: floor(17 x 0.2)
        assertEquals(8, ClutchMath.rawDamage(20, 3, 0.5, 1)); // bed
        assertEquals(0, ClutchMath.rawDamage(40, 3, 0, 1)); // slime
        assertEquals(0, ClutchMath.rawDamage(1, 3, 1, 1)); // never negative
    }

    @Test
    void reductionsStackAndCap() {
        assertEquals(10, ClutchMath.reduced(10, 0, -1), 1e-9);
        assertEquals(10 * 0.52, ClutchMath.reduced(10, 12, -1), 1e-9); // Feather Falling IV
        assertEquals(10 * 0.2, ClutchMath.reduced(10, 28, -1), 1e-9); // capped at 20 points
        assertEquals(10 * 0.8, ClutchMath.reduced(10, 0, 0), 1e-9); // Resistance I
        assertEquals(0, ClutchMath.reduced(10, 0, 4), 1e-9); // Resistance V
        assertEquals(1.0, ClutchMath.reduced(5, 20, -1), 1e-9); // a pearl in two Protection IV and Feather Falling IV
        assertEquals(3.4, ClutchMath.reduced(5, 8, -1), 1e-9); // and without the Feather Falling
    }

    /** A fall that starts in reach clicks at once. */
    @Test
    void shortDropClicksNow() {
        ClutchMath.Landing l = ClutchMath.land(0.5, 2.5, 0.5, 0, 0, 0, G, HW, 0, 0, 0, GROUND, 200);
        assertEquals(0, ClutchMath.clickTick(l, 0.5, 0, 0.5, 0, REACH, new double[]{ClutchMath.STAND_EYE}));
    }

    /**
     * Fast enough, the ground can be skipped over: from 7.0 at 3.92 a tick the feet are at 3.08 next, which a standing
     * eye (4.70 from the ground) can't click from but a crouching one (4.35) can.
     */
    @Test
    void crouchingReachesFurther() {
        ClutchMath.Landing l = ClutchMath.land(0.5, 7.0, 0.5, 0, -3.92, 0, 0, HW, 30, 0, 0, GROUND, 200);
        assertNotNull(l);
        assertEquals(2, l.tick());
        assertEquals(-1, ClutchMath.clickTick(l, 0.5, 0, 0.5, 0, REACH, new double[]{ClutchMath.STAND_EYE}));
        assertEquals(1, ClutchMath.clickTick(l, 0.5, 0, 0.5, 0, REACH, new double[]{ClutchMath.CROUCH_EYE}));
        // a block needs a block of room under the feet: 3.08 has it
        assertEquals(1, ClutchMath.clickTick(l, 0.5, 0, 0.5, 1, REACH, new double[]{ClutchMath.CROUCH_EYE}));
        // the eye used on a tick can change: standing on tick 1 misses
        assertEquals(-1, ClutchMath.clickTick(l, 0.5, 0, 0.5, 0, REACH,
                new double[]{ClutchMath.CROUCH_EYE, ClutchMath.STAND_EYE}));
    }

    /** With the feet already inside the landing cell, a block has no room. */
    @Test
    void blockNeedsRoom() {
        ClutchMath.Landing l = ClutchMath.land(0.5, 0.6, 0.5, 0, -0.5, 0, G, HW, 10, 0, 0, GROUND, 200);
        assertEquals(0, ClutchMath.clickTick(l, 0.5, 0, 0.5, 0, REACH, new double[]{ClutchMath.STAND_EYE}));
        assertEquals(-1, ClutchMath.clickTick(l, 0.5, 0, 0.5, 1, REACH, new double[]{ClutchMath.STAND_EYE}));
    }

    /** Ticks out of reach are skipped to the first one in reach. */
    @Test
    void longDropClicksWhenInReach() {
        ClutchMath.Landing l = ClutchMath.land(0.5, 30, 0.5, 0, 0, 0, G, HW, 0, 0, 0, GROUND, 200);
        int t = ClutchMath.clickTick(l, 0.5, 0, 0.5, 0, REACH, new double[]{ClutchMath.STAND_EYE});
        if (t >= 0) {
            double feet = l.at(t)[1];
            assertTrue(feet + ClutchMath.STAND_EYE <= REACH - ClutchMath.REACH_MARGIN + 1e-9);
            assertTrue(l.at(t - 1)[1] + ClutchMath.STAND_EYE > REACH - ClutchMath.REACH_MARGIN);
        }
    }

    /** A pearl thrown down at terminal speed from high up outruns its thrower by several ticks. */
    @Test
    void pearlLandsFirst() {
        double vy = -3.92;
        ClutchMath.Landing me = ClutchMath.land(0.5, 40, 0.5, 0, vy, 0, G, HW, 50, 0, 0, GROUND, 200);
        double[] p = ClutchMath.pearl(0.5, 40 + ClutchMath.STAND_EYE, 0.5, 0, vy, 0, 90, 0, GROUND, 200);
        assertNotNull(p);
        assertTrue(p[0] <= me.tick() - 2, "pearl " + p[0] + " me " + me.tick());
        assertTrue(p[2] > 0 && p[2] < 6, "teleport height " + p[2]); // the start of its last tick
        assertEquals(0.5, p[1], 1e-9);
        assertEquals(0, p[4], 1e-9);
    }

    /** From low down there is no lead: both arrive together. */
    @Test
    void pearlTooLate() {
        double vy = -3.92;
        ClutchMath.Landing me = ClutchMath.land(0.5, 8, 0.5, 0, vy, 0, G, HW, 50, 0, 0, GROUND, 200);
        double[] p = ClutchMath.pearl(0.5, 8 + ClutchMath.STAND_EYE, 0.5, 0, vy, 0, 90, 0, GROUND, 200);
        assertTrue(p[0] > me.tick() - 2);
    }

    /** Thrown 10 degrees off straight down it drifts the way you face (yaw 0 is +z), and clears your hitbox quickly. */
    @Test
    void slantedPearlDrifts() {
        double[] p = ClutchMath.pearl(0.5, 40 + ClutchMath.STAND_EYE, 0.5, 0, -1.6, 0, 80, 0, GROUND, 200);
        assertNotNull(p);
        assertEquals(0.5, p[1], 1e-9);
        double ticks = p[0];
        assertTrue(p[3] > 0.5 + 0.2 * ticks && p[3] < 0.5 + 0.27 * ticks, "z " + p[3] + " after " + ticks);
        assertTrue(ClutchMath.pearlOffset(80, 2) > 0.5);
    }

    /** Every throw tick and pitch Auto MLG tries, for the fall {@code l}: the bursts that catch you. */
    private static java.util.List<ClutchMath.Burst> allBursts(ClutchMath.Landing l, double kvx, double kvy, double kvz) {
        java.util.List<ClutchMath.Burst> out = new java.util.ArrayList<>();
        for (int i = 0; i < l.tick(); i++) {
            double kx = i == 0 ? kvx : l.at(i)[0] - l.at(i - 1)[0];
            double ky = i == 0 ? kvy : l.at(i)[1] - l.at(i - 1)[1];
            double kz = i == 0 ? kvz : l.at(i)[2] - l.at(i - 1)[2];
            for (int pitch = 90; pitch >= 40; pitch--) {
                ClutchMath.Burst b = ClutchMath.wind(l, i, kx, ky, kz, ClutchMath.STAND_EYE, pitch, 0, HW, GROUND);
                if (b != null) out.add(b);
            }
        }
        return out;
    }

    /** A 20-block drop: a charge thrown down bursts on the ground with your feet still in the air and in its reach. */
    @Test
    void windCatchesATwentyBlockDrop() {
        ClutchMath.Landing l = ClutchMath.land(0.5, 20, 0.5, 0, 0, 0, G, HW, 0, 0, 0, GROUND, 200);
        java.util.List<ClutchMath.Burst> bursts = allBursts(l, 0, 0, 0);
        assertTrue(!bursts.isEmpty());
        for (ClutchMath.Burst b : bursts) {
            assertEquals(ClutchMath.WIND_LIFT, b.y(), 1e-9);              // on the ground's face
            assertTrue(b.distance() <= ClutchMath.WIND_REACH);
        }
        // its last two ticks in the air are at 2.68 and 1.23: only the lower one is in reach, so none survives a move
        // of yours reaching the server early (ahead) or late (behind)
        assertTrue(bursts.stream().noneMatch(b -> b.ahead() || b.behind()));
        // 1.2 higher they are at 2.43 and 0.92, both in reach: a burst on the first also catches the next
        ClutchMath.Landing higher = ClutchMath.land(0.5, 21.2, 0.5, 0, 0, 0, G, HW, 0, 0, 0, GROUND, 200);
        java.util.List<ClutchMath.Burst> two = allBursts(higher, 0, 0, 0);
        assertTrue(two.stream().anyMatch(ClutchMath.Burst::ahead));
        assertTrue(two.stream().noneMatch(ClutchMath.Burst::sure)); // the tick before is at 3.8
        // from 10 up the last three are at 2.44, 1.42 and 0.33: a burst on the middle one is sure either way
        ClutchMath.Landing slow = ClutchMath.land(0.5, 10, 0.5, 0, 0, 0, G, HW, 0, 0, 0, GROUND, 200);
        assertTrue(allBursts(slow, 0, 0, 0).stream().anyMatch(ClutchMath.Burst::sure));
    }

    /**
     * At full speed (3.92 a tick) the last tick in the air decides it: a burst can only catch you on a tick you are
     * within reach of the ground, and the tick before is 3.92 higher.
     */
    @Test
    void windAtFullSpeedNeedsALowLastTick() {
        double vy = -3.92; // (v - 0.08) * 0.98 = v: terminal
        ClutchMath.Landing low = ClutchMath.land(0.5, 1.5 + 3.92 * 5, 0.5, 0, vy, 0, G, HW, 0, 0, 0, GROUND, 200);
        ClutchMath.Landing high = ClutchMath.land(0.5, 3.5 + 3.92 * 5, 0.5, 0, vy, 0, G, HW, 0, 0, 0, GROUND, 200);
        assertEquals(1.5, low.at(low.tick() - 1)[1], 1e-6);
        assertEquals(3.5, high.at(high.tick() - 1)[1], 1e-6);
        java.util.List<ClutchMath.Burst> caught = allBursts(low, 0, vy, 0);
        assertTrue(!caught.isEmpty());
        for (ClutchMath.Burst b : caught) assertTrue(!b.ahead() && !b.behind()); // the next has landed, the one before is 3.9 up
        assertTrue(allBursts(high, 0, vy, 0).isEmpty());
    }

    @Test
    void aBurstCloseUnderTheFeetBeatsOneAtTheEdge() {
        ClutchMath.Burst close = new ClutchMath.Burst(2, 0, 0.25, 0, 0.8, false, false, 1);
        ClutchMath.Burst edge = new ClutchMath.Burst(2, 1.5, 0.25, 0, 2.2, true, false, 1);
        assertTrue(close.solid());
        assertFalse(edge.solid(), "a small knock takes the feet out of it");
        assertTrue(close.score() < edge.score());
        // of two equally close ones, the one that forgives a late move
        assertTrue(new ClutchMath.Burst(2, 0, 0.25, 0, 0.8, true, false, 1).score() < close.score());
    }

    /** No burst after the landing move, none thrown upwards, and none from a charge you fall into. */
    @Test
    void windRefusesWhatCantWork() {
        ClutchMath.Landing l = ClutchMath.land(0.5, 20, 0.5, 0, 0, 0, G, HW, 0, 0, 0, GROUND, 200);
        assertNull(ClutchMath.wind(l, l.tick() - 1, 0, -2, 0, ClutchMath.STAND_EYE, 90, 0, HW, GROUND)); // lands first
        assertNull(ClutchMath.wind(l, 0, 0, 0, 0, ClutchMath.STAND_EYE, -90, 0, HW, GROUND));           // goes up
        assertNull(ClutchMath.wind(l, l.tick(), 0, 0, 0, ClutchMath.STAND_EYE, 90, 0, HW, GROUND));
        // from rest 100 up, a charge straight down at 1.5 a tick is soon overtaken: you fall faster than that
        ClutchMath.Landing tall = ClutchMath.land(0.5, 100, 0.5, 0, 0, 0, G, HW, 0, 0, 0, GROUND, 200);
        assertNull(ClutchMath.wind(tall, 0, 0, 0, 0, ClutchMath.STAND_EYE, 90, 0, HW, GROUND));
    }

    // ---------------------------------------------------------------- the click over a landing (snow, slabs, plants)

    private static final double NONE = Double.NaN;

    /** A single snow layer: an outline 0.125 over the ground, which the feet pass through. */
    @Test
    void aSingleSnowLayerIsClickedOnItsOutline() {
        ClutchMath.ClickTarget c = ClutchMath.clickTarget(0, 62, 0, 63, new double[]{63.125, NONE});
        assertNotNull(c);
        assertEquals(63, c.y());
        assertEquals(63.125, c.top(), 1e-9);
        // a block placed on the snow goes in the cell above it, whose bottom is 0.875 above the outline
        assertEquals(0.875, c.lift(), 1e-9);
    }

    /** A full block: the crosshair hits its top, and a block placed on it starts one cell up with no extra lift. */
    @Test
    void aFullBlockIsClickedAtTheGroundTop() {
        ClutchMath.ClickTarget c = ClutchMath.clickTarget(0, 62, 0, 63, new double[]{NONE, NONE});
        assertNotNull(c);
        assertEquals(62, c.y());
        assertEquals(63, c.top(), 1e-9);
        assertEquals(0, c.lift(), 1e-9);
    }

    /** A slab's top is half a block under the cell above it: a block placed there needs half a block more clearance. */
    @Test
    void aSlabIsClickedAtItsTopAndNeedsTheExtraClearance() {
        ClutchMath.ClickTarget c = ClutchMath.clickTarget(0, 62, 0, 62.5, new double[]{NONE, NONE});
        assertNotNull(c);
        assertEquals(62.5, c.top(), 1e-9);
        assertEquals(0.5, c.lift(), 1e-9);
    }

    /** Grass has an outline 0.8 over the ground: the click goes there, and the water goes one cell above the grass. */
    @Test
    void grassIsClickedOverTheGround() {
        ClutchMath.ClickTarget c = ClutchMath.clickTarget(0, 62, 0, 63, new double[]{63.8, NONE});
        assertNotNull(c);
        assertEquals(63, c.y());
        assertEquals(63.8, c.top(), 1e-9);
        assertEquals(0.2, c.lift(), 1e-9);
    }

    /** A block taller than the band would put the water over the player's head: no click plan. */
    @Test
    void aBlockTallerThanTheBandLeavesNothingToClick() {
        assertNull(ClutchMath.clickTarget(0, 62, 0, 63, new double[]{NONE, 64.8}));
        assertNull(ClutchMath.clickTarget(0, 62, 0, 63, new double[]{63.125, 64.8}));
    }

    @Test
    void aPearlGoesFurtherAsideFromAFasterFall() {
        assertEquals(80, ClutchMath.pearlPitch(0.5));
        assertTrue(ClutchMath.pearlPitch(2.2) < 70);
        assertEquals(60, ClutchMath.pearlPitch(3.9), "but it still has to land close by");
    }
}
