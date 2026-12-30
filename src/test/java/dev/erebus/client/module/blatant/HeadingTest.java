package dev.erebus.client.module.blatant;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Which way Speed and Flight move for the keys held. */
class HeadingTest {
    private static void step(Vec3 s, double x, double z) {
        assertEquals(x, s.x, 1e-3);
        assertEquals(0, s.y, 1e-9);
        assertEquals(z, s.z, 1e-3);
    }

    @Test
    void followsTheView() {
        step(Heading.step(1, 0, 0, 2), 0, 2); // south
        step(Heading.step(1, 0, 90, 2), -2, 0); // west
        step(Heading.step(-1, 0, 90, 2), 2, 0);
        step(Heading.step(0, 1, 0, 2), 2, 0); // facing south, left is east
    }

    @Test
    void diagonalsAreNoFaster() {
        assertEquals(1.25, Heading.step(1, -1, 37, 1.25).length(), 1e-3);
    }
}
