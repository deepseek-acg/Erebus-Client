package dev.erebus.client.module.movement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class EdgesTest {
    private static final double S = 0.1;

    @Test
    void forwardAtYawZeroIsPlusZ() {
        assertArrayEquals(new double[]{0, S}, Edges.push(1, 0, 0, S), 1.0E-6);
    }

    @Test
    void backwardsAtYawZeroIsMinusZ() {
        // walking backwards while bridging: the push points behind the view
        assertArrayEquals(new double[]{0, -S}, Edges.push(-1, 0, 0, S), 1.0E-6);
    }

    @Test
    void forwardAtYaw90IsMinusX() {
        // Minecraft's yaw: 90 degrees looks towards -X
        assertArrayEquals(new double[]{-S, 0}, Edges.push(1, 0, 90, S), 1.0E-6);
    }

    @Test
    void leftAtYawZeroIsPlusX() {
        assertArrayEquals(new double[]{S, 0}, Edges.push(0, 1, 0, S), 1.0E-6);
    }

    @Test
    void aDiagonalIsNoFaster() {
        double[] a = Edges.push(-1, 1, 0, S);
        assertEquals(S, Math.hypot(a[0], a[1]), 1.0E-6);
    }

    @Test
    void noKeysNoPush() {
        assertArrayEquals(new double[]{0, 0}, Edges.push(0, 0, 37, S), 0);
    }
}
