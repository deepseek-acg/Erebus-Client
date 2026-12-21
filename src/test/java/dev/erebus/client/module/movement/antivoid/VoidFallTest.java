package dev.erebus.client.module.movement.antivoid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class VoidFallTest {
    /** Ground with standable blocks at the given "x,y,z" keys (block coordinates, the top is y + 1). */
    private static VoidFall.Ground ground(String... blocks) {
        Set<String> set = new HashSet<>(Set.of(blocks));
        return (x, y, z) -> set.contains(x + "," + y + "," + z);
    }

    @Test
    void fallFromRestCountsTicks() {
        double y = 10, v = 0;
        int tick = 0;
        while (y >= 0) {
            v = (v - 0.08) * 0.98;
            y += v;
            tick++;
        }
        VoidFall.Result r = VoidFall.forecast(0.5, 10, 0.5, 0, 0, 0, 0, ground(), 200);
        assertNotNull(r);
        assertEquals(tick, r.ticksToVoid());
        assertEquals((tick + 1) * 3, r.path().length);
        assertEquals(0.5, r.path()[0], 1e-12);
        assertEquals(10, r.path()[1], 1e-12);
        assertEquals(y, r.path()[tick * 3 + 1], 1e-9);
        // a shorter tick limit stops before the void: no forecast
        assertNull(VoidFall.forecast(0.5, 10, 0.5, 0, 0, 0, 0, ground(), tick - 1));
    }

    @Test
    void groundBelowIsNotVoid() {
        // a standable block at y 3 under the start (its top at 4): the fall lands on it
        assertNull(VoidFall.forecast(0.5, 10, 0.5, 0, 0, 0, 0, ground("0,3,0"), 200));
    }

    @Test
    void groundUnderOneCornerCounts() {
        // x = 2.7: the box's corners are in columns 2 and 3; only column 2 has ground under it
        assertNull(VoidFall.forecast(2.7, 10, 0.6, 0, 0, 0, 0, ground("2,3,0"), 200));
        // one block further out nothing is under the box: a void fall
        assertNotNull(VoidFall.forecast(3.4, 10, 0.6, 0, 0, 0, 0, ground("2,3,0"), 200));
    }

    @Test
    void driftPastIslandEdgeIsVoid() {
        // a 2 x 2 island (columns 0,1 in x and z) at y 3; the player starts just off its edge at y 5
        String[] island = {"0,3,0", "1,3,0", "0,3,1", "1,3,1"};
        VoidFall.Ground g = ground(island);
        assertNotNull(VoidFall.forecast(2.31, 5, 0.6, 0.4, 0, 0, 0, g, 200));
        // drifting back over the island lands on it
        assertNull(VoidFall.forecast(2.31, 5, 0.6, -0.4, 0, 0, 0, g, 200));
    }
}
