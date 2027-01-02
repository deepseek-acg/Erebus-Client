package dev.erebus.client.module.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: how a glide goes on, and when in it the wings have to come off. */
class GlideTest {
    private static final double EYE = 1.62;
    private static final AABB BOX = new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3);

    /** A glide towards +z with the feet {@code up} blocks over theirs and {@code away} blocks short of them. */
    private static Glide at(double up, double away, Vec3 v, float pitch, boolean rocket, boolean steers) {
        return new Glide(new Vec3(0, up + EYE, -away), v, 1, look(pitch), rocket, steers, EYE, BOX, Vec3.ZERO,
                Double.NaN, 3, 1.61, EYE, DiveMath.Resets.NONE);
    }

    private static Vec3 look(double pitch) {
        double p = Math.toRadians(pitch);
        return new Vec3(0, -Math.sin(p), Math.cos(p));
    }

    @Test
    void aGlideFollowsTheView() {
        // the game's own numbers for a level look at 1.5 a tick: the wings carry three quarters of the weight, and a
        // tenth of the sinking turns into speed
        Vec3 v = Glide.step(new Vec3(0, 0, 1.5), look(0));
        assertEquals(-0.01764, v.y, 1e-6);
        assertEquals(1.486782, v.z, 1e-6);
        assertTrue(Glide.step(new Vec3(0, -0.2, 1.5), look(60)).y < Glide.step(new Vec3(0, -0.2, 1.5), look(0)).y);
        Vec3 turned = Glide.step(new Vec3(1, 0, 0), look(0));
        assertTrue(turned.z > 0 && turned.x < 1, "the speed turns towards the view");
    }

    @Test
    void levelAndFarAwayTheWingsStayOn() {
        // six blocks up and on a rocket, 15 blocks short of them: there is all the time to point down at them yet
        assertFalse(at(6, 15, new Vec3(0, 0, 1.6), 0, true, true).release(3));
        assertFalse(at(6, 13, new Vec3(0, 0, 1.6), 0, true, true).release(3));
    }

    @Test
    void theyComeOffWhenTheHitIsDue() {
        // pointed at them, and in reach right after the server's answer
        Vec3 down = look(35).scale(1.6);
        assertTrue(at(4, 6, down, 35, true, true).release(3));
        assertFalse(at(12, 17, down, 35, true, true).release(3));
    }

    @Test
    void neverPointedDownItIsStillTaken() {
        // glided level towards them without ever pointing down: they come off on the way, and the fall gets there
        Vec3 v = new Vec3(0, 0, 1.6);
        double y = 7, z = -25;
        boolean released = false;
        while (z < 0 && !released) {
            Glide g = at(y, -z, v, 0, false, true);
            released = g.release(3);
            if (released) assertTrue(g.hit(3) != null && z > -14, "at " + z);
            v = Glide.step(v, look(0));
            y += v.y;
            z += v.z;
        }
        assertTrue(released);
    }

    @Test
    void theRocketPushesAfterTheMove() {
        // the speed it starts from has the last push in it already, so the next one only counts from the move after
        Vec3 v = new Vec3(0, 0, 1.1), moved = Glide.step(v, look(0));
        Glide g = at(5, 8, v, 0, true, false);
        DiveMath.Hit then = DiveMath.solve(g.eye().add(moved), DiveMath.rocket(moved, look(0)), 1, BOX, Vec3.ZERO, 3,
                1.61, EYE, 60, 0);
        assertEquals(then.eye().z, g.hit(1).eye().z, 1e-9);
        assertEquals(then.ticks() + 1, g.hit(1).ticks());
    }

    @Test
    void theViewTurnsOnceTheSwapIsOut() {
        // two ticks go by on the old view, so a glide that ends with them goes the same way turned or not
        Glide turned = at(4, 12, new Vec3(0, 0, 1.6), 0, true, true);
        Glide kept = at(4, 12, new Vec3(0, 0, 1.6), 0, true, false);
        assertEquals(kept.hit(2).eye().y, turned.hit(2).eye().y, 1e-9);
        assertTrue(turned.hit(4).eye().y < kept.hit(4).eye().y);
    }

    @Test
    void aViewThatHasToComeRoundGetsOneTickMore() {
        int level = 0, pointed = 0;
        for (int up = 4; up <= 9; up++) {
            for (int away = 6; away <= 20; away++) {
                // four ticks of falling after the glide
                Glide flat = at(up, away, new Vec3(0, 0, 1.6), 0, true, true);
                if (flat.hit(3) != null && flat.hit(3).ticks() == 7) {
                    assertTrue(flat.release(3), up + " up, " + away + " away");
                    level++;
                }
                float down = (float) Math.toDegrees(Math.atan2(up - 0.5, away));
                Glide at = at(up, away, look(down).scale(1.6), down, true, true);
                if (at.hit(3) != null && at.hit(3).ticks() == 7 && !at.release(3)) pointed++;
            }
        }
        assertTrue(level > 0 && pointed > 0, level + " level, " + pointed + " pointed");
    }

    @Test
    void noWayInIsNoRelease() {
        assertFalse(at(-5, 6, new Vec3(0, 0, 1.6), 0, false, true).release(3), "they are above");
        assertFalse(at(6, 2, new Vec3(0, 0, -1.6), 0, false, false).release(3), "flying away from them");
    }

    @Test
    void withoutAimTheViewIsKept() {
        // nothing turns you onto them after the swap, so a level view has to get there by itself
        Glide kept = at(3, 9, new Vec3(0, 0, 1.6), 0, true, false);
        Glide turned = at(3, 9, new Vec3(0, 0, 1.6), 0, true, true);
        assertTrue(turned.hit(3).eye().y < kept.hit(3).eye().y);
    }
}
