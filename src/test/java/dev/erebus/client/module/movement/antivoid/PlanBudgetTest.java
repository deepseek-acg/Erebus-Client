package dev.erebus.client.module.movement.antivoid;

import static dev.erebus.client.module.movement.antivoid.VoidSim.TOP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.movement.antivoid.VoidSim.Keys;
import dev.erebus.client.module.movement.antivoid.VoidSim.Player;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** What the planning of one tick may take, all of it together, counted in lookups: each stands for some time. */
class PlanBudgetTest {
    private static final int BUDGET = (int) (VoidSim.BUDGET / VoidSim.LOOKUP);
    /**
     * What a tick may take past its budget: the piece of a search it has begun, up to ten flights, and what it can't do
     * without, that is whether the view as it is lands you and whether the throw can wait. 8,000 falls at four speeds
     * took about 900 at most.
     */
    private static final int OVER = 1000;

    @Test
    void aTickKeepsToTheBudgetWithOnlyAnotherIslandInReach() {
        Random r = new Random(5);
        for (int i = 0; i < 400; i++) {
            int size = 3 + r.nextInt(6), gap = 8 + r.nextInt(13), side = r.nextInt(5) - 2 - size / 2;
            VoidWorld w = new VoidWorld(20).island(300 + side, 300 + side + size, 1 + gap, 1 + gap + size,
                    TOP - 6 + r.nextInt(9));
            check(r, new Player(w, 300.5, in(r, 0, 9), 0.5, in(r, -0.1, 0.1), in(r, -0.5, 0.3), in(r, -0.2, 0.3)));
        }
    }

    @Test
    void aTickKeepsToTheBudgetBesideTheEdge() {
        Random r = new Random(5);
        for (int i = 0; i < 400; i++) {
            int size = 3 + r.nextInt(7);
            VoidWorld w = new VoidWorld(20).island(300 - size / 2, 300 - size / 2 + size, 3 - size, 3, TOP);
            if (r.nextBoolean()) w.island(297, 304, 17, 24, TOP);
            check(r, new Player(w, in(r, 299.5, 301.5), 0.4, 3.31, in(r, -0.2, 0.2), in(r, -0.08, 0.8), in(r, 0.1, 1)));
        }
    }

    /** Plays a fall, one in four with a Block Clutch at work: then the ticks of waiting plan too. */
    private static void check(Random r, Player p) {
        p.clutchFor = r.nextInt(4) == 0 ? 5 + r.nextInt(15) : 0;
        VoidSim.play(p, Keys.NONE, VoidSim.turning((float) in(r, -180, 180), (float) in(r, -10, 60)), 150);
        assertTrue(p.most <= BUDGET + OVER, "a tick took " + p.most + " lookups");
    }

    private static double in(Random r, double from, double to) {
        return from + (to - from) * r.nextDouble();
    }

    @Test
    void theFirstPartIsSpentFirst() {
        long[] now = {100};
        PlanBudget whole = new PlanBudget(() -> now[0], 10), part = whole.part(0.5);
        now[0] = 104;
        assertFalse(part.spent());
        now[0] = 105;
        assertTrue(part.spent());
        assertFalse(whole.spent());
        now[0] = 110;
        assertTrue(whole.spent());
        assertEquals(10, whole.used());
    }
}
