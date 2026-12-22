package dev.erebus.client.module.movement.antivoid;

import static dev.erebus.client.module.movement.antivoid.VoidSim.KILL;
import static dev.erebus.client.module.movement.antivoid.VoidSim.SPRINT;
import static dev.erebus.client.module.movement.antivoid.VoidSim.TOP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.movement.antivoid.DeferRules.Act;
import dev.erebus.client.module.movement.antivoid.VoidSim.Player;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** One tick of {@link FallWatch}; whole falls are in {@link VoidReplayTest}. */
class FallWatchTest {
    private static final VoidWorld HOME = new VoidWorld().island(298, 303, -2, 3, TOP);

    /** The falls the planners were asked for, by how much later their throw starts. */
    private final Map<Integer, VoidFall.Result> falls = new HashMap<>();

    /** Knocked off the platform, looking back at it, while Block Clutch is saving. */
    private FallWatch.Call judge(double push, int spare, boolean pearlFlying) {
        Player p = new Player(HOME, 300.5, 0.4, 3.4, 0, 0.3136, 0.36);
        VoidSim.Camera view = VoidSim.turning(180, 10);
        return FallWatch.judge(new FallWatch.Look(p.body(0), p.body(push), HOME, KILL, VoidSim.MAX_TICKS, SPRINT, false,
                false, true, false, false, true, spare, VoidSim.BUDGET), (fall, delay) -> {
            falls.put(delay, fall);
            return p.planner(view, fall, delay);
        }, new VoidSave(), now -> pearlFlying);
    }

    @Test
    void theWaitCountsTheKeysYouGoOnHolding() {
        assertEquals(Act.WAIT, judge(SPRINT, 0, false).act());
        int margin = FallWatch.MARGIN_TICKS;
        assertTrue(falls.get(margin).path()[margin][2] > falls.get(0).path()[margin][2] + 0.05);
    }

    @Test
    void theWaitEndsWhereASlowConnectionWouldBeTooLate() {
        assertEquals(Act.WAIT, judge(0, 2, false).act());
        assertEquals(Act.THROW, judge(0, 200, false).act());
    }

    @Test
    void aPearlOnItsWayIsEnough() {
        FallWatch.Call c = judge(0, 0, true);
        assertEquals(Act.NONE, c.act());
        assertEquals("pearl in flight", c.why());
    }
}
