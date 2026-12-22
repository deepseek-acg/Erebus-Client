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
        assertEquals(tick, r.ticksToVoid());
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
        VoidFall.Result a = VoidFall.forecast(coast, 4, w, 0, 200);
        VoidFall.Result b = VoidFall.forecast(held, 4, w, 0, 200);
        VoidFall.Result all = VoidFall.forecast(held, w, 0, 200);
        assertEquals(a.ticksToVoid(), b.ticksToVoid());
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
