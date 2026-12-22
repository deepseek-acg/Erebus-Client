package dev.erebus.client.module.movement.antivoid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.movement.BridgeMath;
import org.junit.jupiter.api.Test;

class VoidFallTest {
    /** Full blocks at the given "x,y,z" keys (the top is y + 1). */
    private static VoidWorld ground(String... blocks) {
        VoidWorld w = new VoidWorld();
        for (String b : blocks) {
            String[] c = b.split(",");
            int x = Integer.parseInt(c[0]), y = Integer.parseInt(c[1]), z = Integer.parseInt(c[2]);
            w.island(x, x + 1, z, z + 1, y + 1);
        }
        return w;
    }

    private static BridgeMath.Body body(double x, double y, double z, double vx, double vy, double vz) {
        return new BridgeMath.Body(x, y, z, vx, vy, vz, 0.08, 0.3, 1.8, 1.62, 0, false, BridgeMath.GROUND_DRAG, 0, 0);
    }

    private static VoidFall.Result forecast(double x, double y, double z, double vx, double vy, double vz,
                                            double killY, VoidWorld w, int maxTicks) {
        return VoidFall.forecast(body(x, y, z, vx, vy, vz), w, killY, maxTicks);
    }

    @Test
    void fallFromRestCountsTicks() {
        double y = 10, v = 0;
        int tick = 0;
        while (y >= 0) {
            y += v; // the game moves you first and slows you after (LivingEntity.travelInAir)
            v = (v - 0.08) * 0.98;
            tick++;
        }
        VoidFall.Result r = forecast(0.5, 10, 0.5, 0, 0, 0, 0, ground(), 200);
        assertNotNull(r);
        assertEquals(tick, r.ticks());
        assertEquals(tick + 1, r.path().length);
        assertEquals(0.5, r.path()[0][0], 1e-12);
        assertEquals(10, r.path()[0][1], 1e-12);
        assertEquals(y, r.path()[tick][1], 1e-9);
        // a shorter tick limit stops before the void: no forecast
        assertNull(forecast(0.5, 10, 0.5, 0, 0, 0, 0, ground(), tick - 1));
    }

    @Test
    void groundBelowIsNotVoid() {
        // a standable block at y 3 under the start (its top at 4): the fall lands on it
        assertNull(forecast(0.5, 10, 0.5, 0, 0, 0, 0, ground("0,3,0"), 200));
    }

    @Test
    void groundUnderOneCornerCounts() {
        // x = 2.7: the box's corners are in columns 2 and 3; only column 2 has ground under it
        assertNull(forecast(2.7, 10, 0.6, 0, 0, 0, 0, ground("2,3,0"), 200));
        // one block further out nothing is under the box: a void fall
        assertNotNull(forecast(3.4, 10, 0.6, 0, 0, 0, 0, ground("2,3,0"), 200));
    }

    @Test
    void driftPastIslandEdgeIsVoid() {
        // a 2 x 2 island (columns 0,1 in x and z) at y 3; the player starts just off its edge at y 5
        String[] island = {"0,3,0", "1,3,0", "0,3,1", "1,3,1"};
        VoidWorld g = ground(island);
        assertNotNull(forecast(2.31, 5, 0.6, 0.4, 0, 0, 0, g, 200));
        // drifting back over the island lands on it
        assertNull(forecast(2.31, 5, 0.6, -0.4, 0, 0, 0, g, 200));
    }

    @Test
    void slabsStairsAndCarpetStopAFall() {
        VoidWorld slab = new VoidWorld().part(0, 3, 0, 1, 3.5, 1);
        assertNull(forecast(0.5, 10, 0.5, 0, 0, 0, 0, slab, 200));
        VoidWorld carpet = ground("0,3,0").part(0, 4, 0, 1, 4.0625, 1);
        assertNull(forecast(0.5, 10, 0.5, 0, 0, 0, 0, carpet, 200));
    }

    /** An island 20 deep, x and z from 0 to 3, its top at 40. */
    private static VoidWorld thick() {
        return new VoidWorld(20).island(0, 4, 0, 4, 40);
    }

    @Test
    void theSideOfAThickIslandStopsYouAndHoldsNobody() {
        BridgeMath.Body into = new BridgeMath.Body(4.5, 38, 2, -0.3, 0, 0.05, 0.08, 0.3, 1.8, 1.62, 0, false,
                BridgeMath.GROUND_DRAG, -0.026, 0);
        VoidFall.Result r = VoidFall.forecast(into, thick(), 0, 200);
        assertNotNull(r);
        for (double[] at : r.path()) {
            if (at[1] > 20 - 1.8) assertTrue(at[0] >= 4.3 - 1.0E-6, "inside the island at " + at[0] + ", " + at[1]);
        }
        assertTrue(r.path()[10][2] > 2.2, "goes on along the side");
        // below the island nothing holds a key back any more; without one the speed is gone
        assertTrue(r.path()[r.ticks()][0] < 4);
        assertEquals(4.3, VoidFall.forecast(BridgeMath.coast(into), thick(), 0, 200).path()[r.ticks()][0], 1.0E-6);
    }

    @Test
    void onlyTheTopOfAThickIslandIsInReach() {
        assertFalse(reaches(body(4.5, 38, 2, 0, 0, 0), thick()));
        assertTrue(reaches(body(4.4, 40.5, 2, 0, 0, 0), thick()));
        // a ledge inside its side is as good as any ground
        assertTrue(reaches(body(4.5, 38, 2, 0, 0, 0), thick().part(4, 29, 0, 5, 30, 4)));
    }

    @Test
    void aTopIsGroundOnlyWithRoomToStandOnIt() {
        double[] over = {0.2, 0.2, 0.8, 0.8};
        VoidWorld low = ground("0,3,0").part(0, 5.5, 0, 1, 6, 1), high = ground("0,3,0").part(0, 5.8, 0, 1, 6, 1);
        VoidWorld ladder = ground("0,3,0").part(0, 4, 0, 1, 5, 0.1875);
        assertEquals(Double.NEGATIVE_INFINITY, low.below(over[0], over[1], over[2], over[3], 5, 0));
        assertEquals(4, high.below(over[0], over[1], over[2], over[3], 5, 0));
        assertEquals(4, ladder.below(over[0], over[1], over[2], over[3], 4.5, 0));
    }

    @Test
    void aCeilingStopsAJump() {
        VoidWorld w = new VoidWorld().part(0, 12, 0, 1, 13, 1);
        VoidFall.Result r = forecast(0.5, 10, 0.5, 0, 0.42, 0, 0, w, 200);
        assertNotNull(r);
        double highest = 0;
        for (double[] at : r.path()) highest = Math.max(highest, at[1]);
        assertEquals(10.2, highest, 1.0E-9);
        assertTrue(r.path()[r.ticks()][1] < 0 && r.path()[r.ticks() - 1][1] >= 0);
    }

    @Test
    void aLandingEndsWhereYouComeDown() {
        VoidFall.Result r = VoidFall.follow(body(0.5, 10, 0.5, 0, 0, 0), 0, ground("0,3,0"), 0, 200);
        assertTrue(r.lands());
        assertEquals(4, r.path()[r.ticks()][1]);
        assertEquals(6, r.fall(), 1.0E-9);
        assertTrue(r.survived(7) && !r.survived(6));
        VoidFall.Result after = r.standing(10);
        assertEquals(r.ticks() + 10, after.ticks());
        assertEquals(4, after.path()[after.ticks()][1]);
    }

    @Test
    void groundBelowTheKillHeightIsNoGround() {
        assertNotNull(forecast(0.5, 10, 0.5, 0, 0, 0, 5, ground("0,3,0"), 200));
    }

    @Test
    void steeringBackCountsOnlyWhileItLands() {
        VoidWorld w = ground("0,3,0");
        // just off the edge and slow: pushing back brings you down on it
        assertTrue(reaches(body(1.31, 6, 0.5, 0.05, 0, 0), w));
        assertFalse(reaches(body(1.31, 4.5, 0.5, 0.4, 0, 0), w));
    }

    @Test
    void anyPushForAnyWhileIsWithinReach() {
        // from rest, 23 lower: a push all the way comes down past this block, none at all short of it
        BridgeMath.Body b = body(0.1, 27, 0.5, 0, 0, 0);
        VoidWorld w = ground("3,3,0");
        assertNotNull(VoidFall.forecast(b, w, 0, 200));
        assertNotNull(VoidFall.forecast(new BridgeMath.Body(0.1, 27, 0.5, 0, 0, 0, b.gravity(), 0.3, 1.8, 1.62,
                0, false, BridgeMath.GROUND_DRAG, 0.028, 0), w, 0, 200));
        assertTrue(reaches(b, w));
        assertFalse(reaches(b, ground("5,3,0")));
        // the same way off, but along both sides: in the square around the circle, not in the circle
        assertTrue(reaches(body(0.1, 27, 0.1, 0, 0, 0), ground("2,3,2")));
        assertFalse(reaches(body(-0.1, 27, -0.1, 0, 0, 0), ground("3,3,3")));
    }

    private static boolean reaches(BridgeMath.Body b, VoidWorld w) {
        return VoidFall.reaches(b, w, 0, 200, 0.02);
    }

    @Test
    void keysHeldForAWhileMoveTheFall() {
        VoidWorld w = ground("50,3,0");
        BridgeMath.Body coast = body(0.5, 60, 0.5, 0.1, 0.2, 0);
        BridgeMath.Body held = new BridgeMath.Body(0.5, 60, 0.5, 0.1, 0.2, 0, coast.gravity(), 0.3, 1.8, 1.62, 0, false,
                BridgeMath.GROUND_DRAG, 0.026, 0);
        VoidFall.Result a = VoidFall.follow(coast, 4, w, 0, 200);
        VoidFall.Result b = VoidFall.follow(held, 4, w, 0, 200);
        VoidFall.Result all = VoidFall.forecast(held, w, 0, 200);
        assertEquals(a.ticks(), b.ticks());
        for (int t = 0; t < b.path().length; t++) {
            assertEquals(all.path()[t][1], b.path()[t][1], 1.0E-9, "the fall is the same, tick " + t);
        }
        assertEquals(all.path()[4][0], b.path()[4][0], 1.0E-9);
        // on its own from there: what was pushed so far slows by the air's drag
        double at4 = b.path()[4][0] - b.path()[3][0], at5 = b.path()[5][0] - b.path()[4][0];
        assertEquals(at4 * BridgeMath.AIR_DRAG, at5, 1.0E-9);
        assertTrue(b.path()[20][0] > a.path()[20][0] && b.path()[20][0] < all.path()[20][0]);
    }
}
