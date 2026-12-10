package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShieldMathTest {
    /** A player standing at the origin. */
    private static final double[] ME = {-0.3, 0, -0.3, 0.3, 1.8, 0.3};
    private static final double[] STILL = {0, 0};

    /** Someone dropping from 10 blocks straight above reaches you with well over a smash's fall. */
    @Test
    void dropFromAboveIsASmash() {
        double[] eye = {0, 10 + 1.62, 0};
        ShieldMath.Contact c = ShieldMath.contact(eye, new double[]{0, 0, 0}, false, 0, ME, STILL, ShieldMath.REACH, 40);
        assertNotNull(c);
        // their eye comes within 3 blocks of your head (y 1.8) at y 4.8, feet at about 3.2: fallen at least 6.8, and
        // at most one tick's drop (about 0.8 by then) past it, since contact is the first whole tick inside reach
        assertTrue(c.fall() >= 6.8 && c.fall() < 6.8 + 0.9, "fall " + c.fall());
        assertTrue(c.fall() > ShieldMath.SMASH_FALL);
        assertEquals(0, c.dx(), 1e-9);
        assertEquals(0, c.dz(), 1e-9);
        // vanilla free fall from rest covers about 7.6 blocks in 14 ticks (and the 10 to the ground in 16)
        assertEquals(14, c.tick());
    }

    /** A jump next to you falls about 1.25 blocks: never a smash. */
    @Test
    void jumpIsNoSmash() {
        // the top of a jump, two blocks to the side
        double[] eye = {2, 1.25 + 1.62, 0};
        ShieldMath.Contact c = ShieldMath.contact(eye, new double[]{0, 0, 0}, false, 0, ME, STILL, ShieldMath.REACH, 40);
        assertNotNull(c);
        assertTrue(c.fall() <= ShieldMath.SMASH_FALL, "fall " + c.fall());
    }

    /** A fall that lands well away from you never reaches you. */
    @Test
    void fallElsewhereIsNoContact() {
        double[] eye = {8, 10 + 1.62, 0};
        assertNull(ShieldMath.contact(eye, new double[]{0, 0, 0}, false, 0, ME, STILL, ShieldMath.REACH, 40));
    }

    /** A glider in a straight line at you comes into reach, and the side it comes from is where it will be then. */
    @Test
    void gliderComesFromItsSide() {
        double[] eye = {20, 12, 0};
        double[] v = {-1, -0.6, 0};
        ShieldMath.Contact c = ShieldMath.contact(eye, v, true, 1, ME, STILL, ShieldMath.REACH, 40);
        assertNotNull(c);
        assertTrue(c.dx() > 0.5, "still to the +x side at contact: " + c.dx());
        // diving faster than half a block a tick, so the fall isn't held at 1
        assertTrue(c.fall() > 1);
    }

    /**
     * A diver coming across you, who may swing on any tick from the first in reach to the last above your feet: the way
     * Face attacker turns covers all of those ticks. Facing where they are on the first tick alone does not: by the
     * time they are over you they are on the other side of that line.
     */
    @Test
    void coverYawFacesTheWholeWindow() {
        // 4.35 blocks off to +x and a little to +z, 9 up, drifting across over your head towards -x at 0.3 a tick
        double[] eye = {4.35, 9 + 1.62, 0.2};
        double[] v = {-0.3, 0, 0};
        ShieldMath.Contact c = ShieldMath.contact(eye, v, false, 0, ME, STILL, ShieldMath.REACH, 40);
        assertNotNull(c);
        float cover = c.coverYaw();
        float first = ShieldMath.yawTo(c.dx(), c.dz());
        int ticks = 0, firstMisses = 0;
        // walk the same fall on through the window and check the shield faces every tick of it
        double ex = eye[0], ey = eye[1], ez = eye[2], vy = 0;
        for (int k = 1; k <= 40; k++) {
            vy = (vy - ShieldMath.GRAVITY) * ShieldMath.DRAG;
            ex += v[0];
            ey += vy;
            ez += v[2];
            if (k < c.tick()) continue;
            if (ey - 1.62 <= ME[1] || ShieldMath.distanceToBox(ex, ey, ez, ME) > ShieldMath.REACH) break;
            ticks++;
            assertTrue(ShieldMath.faces(cover, ex, ez), "tick " + k + " at " + ex + ", " + ez + " outside yaw " + cover);
            if (!ShieldMath.faces(first, ex, ez)) firstMisses++;
        }
        assertTrue(ticks >= 3, "window " + ticks);
        assertTrue(firstMisses > 0, "the first tick's direction alone should miss some of the window");
    }

    /**
     * A lunge from behind that would carry them over you and out the front: the shield faces where they come in, not
     * the ticks after they have passed.
     */
    @Test
    void coverYawFacesTheWayInOnAPassThrough() {
        double[] eye = {0, 5 + 1.62, -8};
        double[] me = {0, 0.9, 0};
        ShieldMath.Contact c = ShieldMath.contact(eye, ShieldMath.lunge(eye, new double[]{0, -0.2, 0}, me, 3), false, 3,
                ME, STILL, ShieldMath.REACH, 30);
        assertNotNull(c);
        assertTrue(ShieldMath.offAngle(c.coverYaw(), 0, -1) < 1, "faces -z, where they come from: " + c.coverYaw());
    }

    /** Someone straight overhead with no drift: their own side, the only thing to go on. */
    @Test
    void coverYawStraightDown() {
        double[] eye = {0.2, 10 + 1.62, 0};
        ShieldMath.Contact c = ShieldMath.contact(eye, new double[]{0, 0, 0}, false, 0, ME, STILL, ShieldMath.REACH, 40);
        assertNotNull(c);
        assertTrue(ShieldMath.offAngle(c.coverYaw(), 1, 0) < 1e-3, "faces +x: " + c.coverYaw());
    }

    /**
     * Someone 9 blocks off and 5 up, falling slowly with nothing on course for you: not a contact as they are, but a
     * Lunge III jab at you now throws them in, and the throw slows in the air rather than carrying on for ever.
     */
    @Test
    void lungeBringsThemIn() {
        double[] eye = {9, 5 + 1.62, 0};
        double[] v = {0, -0.1, 0};
        double[] me = {0, 0.9, 0};
        assertNull(ShieldMath.contact(eye, v, false, 3, ME, STILL, ShieldMath.REACH, 30));
        double[] lunged = ShieldMath.lunge(eye, v, me, 3);
        assertEquals(-3 * ShieldMath.LUNGE_PER_LEVEL, lunged[0], 1e-9, "the push is flat, towards you");
        assertEquals(-0.1, lunged[1], 1e-9);
        ShieldMath.Contact c = ShieldMath.contact(eye, lunged, false, 3, ME, STILL, ShieldMath.REACH, 30);
        assertNotNull(c);
        assertTrue(c.tick() <= 10, "in reach within 10 ticks: " + c.tick());
        assertTrue(c.fall() > ShieldMath.SMASH_FALL, "with a smash's fall: " + c.fall());
        assertTrue(c.dx() > 0, "still on their side");
        // a lunge from 20 blocks off is spent before it gets there
        double[] far = {20, 5 + 1.62, 0};
        assertNull(ShieldMath.contact(far, ShieldMath.lunge(far, v, me, 3), false, 3, ME, STILL, ShieldMath.REACH, 30));
    }

    /**
     * A hop on flat ground near you, played forward as a Lunge: over no ground it "falls" on through the floor and
     * reads as a smash; with the floor there it lands before it gets one.
     */
    @Test
    void hopLandsOnTheFloor() {
        // 8 blocks off, on the way down from a hop's top (feet 1 up, falling 0.2 a tick, 0.3 fallen so far)
        double[] eye = {0, 1 + 1.62, -8};
        double[] me = {0, 0.9, 0};
        double[] v = ShieldMath.lunge(eye, new double[]{0, -0.2, 0}, me, 3);
        ShieldMath.Floor flat = (x, z, from, to) -> to <= 0 && from >= 0 ? 0 : Double.NEGATIVE_INFINITY;
        ShieldMath.Contact through = ShieldMath.contact(eye, v, false, 0.3, ME, STILL, ShieldMath.REACH, 30);
        ShieldMath.Contact landed = ShieldMath.contact(eye, v, false, 0.3, ME, STILL, ShieldMath.REACH, 30, flat);
        assertNotNull(through);
        assertTrue(through.fall() > ShieldMath.SMASH_FALL, "through the floor it reads as a smash: " + through.fall());
        assertTrue(landed == null || landed.fall() <= ShieldMath.SMASH_FALL,
                "on the floor it is no smash: " + (landed == null ? "lands first" : landed.fall()));
    }

    /** The air slows a throw down to what air control keeps up, and leaves that alone. */
    @Test
    void airStepSlowsThrowsOnly() {
        double[] slow = ShieldMath.airStep(0.2, 0);
        assertEquals(0.2, slow[0], 1e-9);
        double[] fast = ShieldMath.airStep(1.0, 0);
        assertEquals(0.91, fast[0], 1e-9);
        double[] almost = ShieldMath.airStep(0.3, 0);
        assertEquals(ShieldMath.AIR_CRUISE, almost[0], 1e-9);
    }

    /** An elytra flyer passing to the side, at speed: turned straight at you they arrive within the lead. */
    @Test
    void gliderTurningAtYou() {
        double[] eye = {14, 8, 6};
        double[] v = {-1.4, -0.3, 0}; // flying past, 6 blocks to the side
        double[] me = {0, 0.9, 0};
        assertNull(ShieldMath.contact(eye, v, true, 1, ME, STILL, ShieldMath.REACH, 30));
        assertTrue(ShieldMath.headingOff(eye, v, me) < 60, "heading roughly your way");
        ShieldMath.Contact c = ShieldMath.contact(eye, ShieldMath.glideAt(eye, v, me), true, 1, ME, STILL,
                ShieldMath.REACH, 30);
        assertNotNull(c);
        assertTrue(c.tick() <= 12, "tick " + c.tick());
        // flying away from you is not heading your way
        assertTrue(ShieldMath.headingOff(eye, new double[]{1.4, 0, 0}, me) > 90);
    }

    /** Pitch: level is 0, looking up is negative. */
    @Test
    void pitchToLooksUp() {
        assertEquals(0, ShieldMath.pitchTo(0, 5), 1e-6);
        assertEquals(-45, ShieldMath.pitchTo(3, 3), 1e-4);
        assertEquals(-90, ShieldMath.pitchTo(3, 0), 1e-4);
    }

    /** A slow glide keeps the fall held at 1, the way the server does. */
    @Test
    void slowGlideHoldsFall() {
        double f = 1;
        for (int i = 0; i < 20; i++) f = ShieldMath.nextFall(f, -0.3, true);
        assertEquals(1, f, 1e-9);
        assertEquals(1.6, ShieldMath.nextFall(1, -0.6, true), 1e-9);
        assertEquals(2, ShieldMath.nextFall(2, 0.4, false), 1e-9, "going up leaves the fall");
    }

    /** The shield's angle: flat, from the view vector (-sin yaw, cos yaw), 90 straight above. */
    @Test
    void shieldAngle() {
        // yaw 0 faces +z
        assertEquals(0, ShieldMath.offAngle(0, 0, 5), 1e-6);
        assertEquals(180, ShieldMath.offAngle(0, 0, -5), 1e-6);
        assertEquals(90, ShieldMath.offAngle(0, 5, 0), 1e-6);
        // yaw 90 faces -x
        assertEquals(0, ShieldMath.offAngle(90, -5, 0), 1e-6);
        assertEquals(90, ShieldMath.offAngle(0, 0, 0), 1e-6);
        assertTrue(ShieldMath.faces(0, 0, 0), "exactly overhead is blocked");
        assertFalse(ShieldMath.faces(0, 0.1, -1));
        for (double dx : new double[]{-3, 0.2, 4}) {
            for (double dz : new double[]{-2, 0.5, 3}) {
                assertEquals(0, ShieldMath.offAngle(ShieldMath.yawTo(dx, dz), dx, dz), 1e-4);
            }
        }
    }

    @Test
    void leadCoversRaiseAndLag() {
        assertEquals(ShieldMath.BLOCK_DELAY + ShieldMath.VIEW_LAG + 1, ShieldMath.lead(0, 0));
        assertEquals(ShieldMath.BLOCK_DELAY + 2 + ShieldMath.VIEW_LAG + 1 + 1, ShieldMath.lead(2, 1));
    }
}
