package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class HeldViewMoveTest {
    private static final double EPS = 1e-9;

    /**
     * The world direction the game makes of a key vector, as {@code Entity.getInputVector}: normalized when longer
     * than one, then turned by the yaw.
     */
    private static double[] world(double strafe, double forward, float yaw) {
        double len = Math.hypot(strafe, forward);
        double sx = strafe / len, sz = forward / len;
        double rad = Math.toRadians(yaw);
        double sin = Math.sin(rad), cos = Math.cos(rad);
        return new double[]{sx * cos - sz * sin, sz * cos + sx * sin};
    }

    /** No view held: the game's own yaw is the player's, as before. */
    @Test
    void notHeldUsesThePlayerYaw() {
        assertEquals(37f, HeldViewMove.yaw(37f, -120f, false));
    }

    /** A held view: the keys go by the view. */
    @Test
    void heldUsesTheViewYaw() {
        assertEquals(-120f, HeldViewMove.yaw(37f, -120f, true));
    }

    /** Whatever way the body was turned, every key walks and strafes as it would with the view as the body. */
    @Test
    void keysGoByTheViewWhateverTheBodyDoes() {
        float[] bodies = {0f, 0f, 0f, -135f, 30f};
        float[] views = {0f, 90f, 180f, 45f, -170f};
        double[][] keys = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}, {-1, 1}, {1, 1}}; // W, S, A, D, W+D, W+A
        for (int i = 0; i < bodies.length; i++) {
            float moveYaw = HeldViewMove.yaw(bodies[i], views[i], true);
            for (double[] key : keys) {
                double[] expected = world(key[0], key[1], views[i]);
                double[] actual = world(key[0], key[1], moveYaw);
                assertEquals(expected[0], actual[0], EPS,
                        "x, body " + bodies[i] + " view " + views[i] + " key " + key[0] + "," + key[1]);
                assertEquals(expected[1], actual[1], EPS,
                        "z, body " + bodies[i] + " view " + views[i] + " key " + key[0] + "," + key[1]);
            }
        }
    }

    /** The hold's state decides the yaw: held and the catch-up go by the view, off by the player. */
    @Test
    void theHoldStateChoosesTheYaw() throws Exception {
        Field viewYaw = HeldView.class.getDeclaredField("viewYaw");
        viewYaw.setAccessible(true);
        viewYaw.setFloat(null, 120f);
        assertEquals(120f, HeldView.moveYaw(37f, HeldView.State.HELD));
        assertEquals(120f, HeldView.moveYaw(37f, HeldView.State.SYNCING));
        assertEquals(37f, HeldView.moveYaw(37f, HeldView.State.OFF));
    }

    /** A body turned right round to aim: W still goes where the camera looks, which is now opposite the body. */
    @Test
    void aHalfTurnedBodyStillWalksWhereTheViewLooks() {
        double[] body = world(0, 1, 0f);
        double[] walked = world(0, 1, HeldViewMove.yaw(0f, 180f, true));
        assertEquals(-body[0], walked[0], EPS);
        assertEquals(-body[1], walked[1], EPS);
        assertNotEquals(body[1], walked[1]);
    }
}
