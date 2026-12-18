package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.erebus.client.module.combat.bow.MotionTrack.Sample;
import org.junit.jupiter.api.Test;

class MotionTrackTest {
    private static Sample at(int tick, double x) {
        return new Sample(tick, x, 64, 0, true, 0f, false, false, 0);
    }

    @Test
    void everySecondTickIsFilledInEvenly() {
        MotionTrack m = new MotionTrack();
        m.arrive(at(0, 0));
        assertEquals(2, m.arrive(at(2, 0.4)));
        assertEquals(2, m.arrive(at(4, 0.8)));
        assertEquals(5, m.size());
        for (int back = 0; back < 5; back++) {
            assertEquals(4 - back, m.get(back).tick());
            assertEquals(0.2 * (4 - back), m.get(back).x(), 1e-12);
        }
    }

    @Test
    void staleOrRepeatedTickIsIgnored() {
        MotionTrack m = new MotionTrack();
        m.arrive(at(5, 1));
        assertEquals(0, m.arrive(at(5, 2)));
        assertEquals(0, m.arrive(at(3, 2)));
        assertEquals(1, m.size());
        assertEquals(1, m.get(0).x(), 1e-12);
    }

    @Test
    void longGapStartsAgain() {
        MotionTrack m = new MotionTrack();
        m.arrive(at(0, 0));
        m.arrive(at(1, 0.2));
        assertEquals(1, m.arrive(at(40, 9)));
        assertEquals(1, m.size());
        assertEquals(40, m.get(0).tick());
    }
}
