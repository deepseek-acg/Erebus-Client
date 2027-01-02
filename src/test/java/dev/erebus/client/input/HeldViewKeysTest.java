package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The key translation for a held view: the walk it makes against the walk the keys meant on screen. */
class HeldViewKeysTest {
    /** The world direction a key vector walks at a yaw, as Entity.getInputVector turns it (unnormalised). */
    private static double[] world(int forward, int strafe, float yaw) {
        double r = Math.toRadians(yaw), sin = Math.sin(r), cos = Math.cos(r);
        return new double[]{strafe * cos - forward * sin, forward * cos + strafe * sin};
    }

    private static double angleBetween(double[] a, double[] b) {
        double dot = a[0] * b[0] + a[1] * b[1];
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot / Math.hypot(a[0], a[1]) / Math.hypot(b[0], b[1])))));
    }

    @Test
    void theSameYawKeepsTheKeys() {
        for (int f = -1; f <= 1; f++) {
            for (int s = -1; s <= 1; s++) {
                assertArrayEquals(new int[]{f, s}, HeldViewKeys.translate(f, s, 37f, 37f));
            }
        }
    }

    @Test
    void aHalfTurnMakesForwardBackward() {
        assertArrayEquals(new int[]{-1, 0}, HeldViewKeys.translate(1, 0, 180f, 0f));
        assertArrayEquals(new int[]{0, -1}, HeldViewKeys.translate(0, 1, -180f, 0f));
    }

    /** What the bot's feet press for a walk they want while a view is held. */
    @Test
    void theYawsSwappedGiveTheKeysForAWalk() {
        for (float view = -180; view <= 180; view += 11.9f) {
            for (int f = -1; f <= 1; f++) {
                for (int s = -1; s <= 1; s++) {
                    int[] pressed = HeldViewKeys.translate(f, s, view, 30f);
                    assertArrayEquals(new int[]{f, s}, HeldViewKeys.translate(pressed[0], pressed[1], 30f, view));
                }
            }
        }
    }

    @Test
    void noKeysStayNoKeys() {
        assertArrayEquals(new int[]{0, 0}, HeldViewKeys.translate(0, 0, 90f, -45f));
    }

    @Test
    void everyWalkIsWithinHalfAStepOfTheMeantOne() {
        for (float body = -360; body <= 360; body += 7.3f) {
            for (float view = -180; view <= 180; view += 11.9f) {
                for (int f = -1; f <= 1; f++) {
                    for (int s = -1; s <= 1; s++) {
                        if (f == 0 && s == 0) continue;
                        int[] k = HeldViewKeys.translate(f, s, body, view);
                        double off = angleBetween(world(k[0], k[1], body), world(f, s, view));
                        assertTrue(off <= 22.5 + 1e-6, "body " + body + " view " + view + " keys " + f + "," + s
                                + " walked " + off + " degrees off");
                    }
                }
            }
        }
    }

    @Test
    void aRightAngleIsExact() {
        for (int f = -1; f <= 1; f++) {
            for (int s = -1; s <= 1; s++) {
                if (f == 0 && s == 0) continue;
                for (float delta : new float[]{90f, -90f, 45f, 135f}) {
                    int[] k = HeldViewKeys.translate(f, s, 10f, 10f + delta);
                    assertTrue(angleBetween(world(k[0], k[1], 10f), world(f, s, 10f + delta)) < 1e-6);
                }
            }
        }
    }

    /** A heading lasts for the tick it was asked for: the keys are read once the tick count has gone up by one. */
    @Test
    void aHeadingLastsOneTick() {
        HeldViewKeys.headingOver();
        assertFalse(HeldViewKeys.fresh(0));
        HeldViewKeys.headingAt = 100;
        assertTrue(HeldViewKeys.fresh(100));
        assertTrue(HeldViewKeys.fresh(101));
        assertFalse(HeldViewKeys.fresh(102));
        assertFalse(HeldViewKeys.fresh(0), "a respawn starts the count again");
        HeldViewKeys.headingOver();
        assertFalse(HeldViewKeys.fresh(100));
    }
}
