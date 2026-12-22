package dev.erebus.client.module.movement.antivoid;

import static dev.erebus.client.module.movement.antivoid.VoidSim.KILL;
import static dev.erebus.client.module.movement.antivoid.VoidSim.SPRINT;
import static dev.erebus.client.module.movement.antivoid.VoidSim.TOP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
        return FallWatch.judge(new FallWatch.Look(p.body(0), p.body(push), HOME, KILL, VoidSim.MAX_TICKS,
                VoidSim.DEADLY, SPRINT, false, false, true, false, false, true, spare,
                p::budget), (fall, delay) -> {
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

    @Test
    void aThrowUnderWayStopsOnlyWhenHeLandsWithTheKeysHeHoldsToo() {
        VoidWorld low = new VoidWorld(20).island(298, 303, 5, 10, TOP - 10), lower = new VoidWorld(20)
                .island(298, 303, 5, 10, TOP - 30);
        Player p = new Player(low, 300.5, 0, 6, 0, -0.0784, 0.1);
        assertNull(underWay(p, low, 0));
        assertNotNull(underWay(p, low, 0.1), "the held key would carry him past it");
        assertNotNull(underWay(p, lower, 0), "coming down there would kill him");
        assertTrue(underWay(p, low, 0.1).ticks() > underWay(p, lower, 0).ticks(), "a landing he survives ends nothing");
    }

    private static VoidFall.Result underWay(Player p, VoidWorld w, double push) {
        return FallWatch.underWay(p.body(0), p.body(push), w, KILL, VoidSim.MAX_TICKS, VoidSim.DEADLY);
    }

    /** Falling past the edge with a block in front of him, and no key that saves him: a moment later it is gone. */
    @Test
    void aThrowAtABlockWaitsForAClearView() {
        for (boolean blocked : new boolean[]{true, false}) {
            VoidWorld w = new VoidWorld(20).island(290, 311, -18, 3, TOP);
            Player p = new Player(w, 300.5, -0.4, 5, 0, -0.3, 0.3);
            if (blocked) p.blockedFrom = p.y + VoidSim.EYE - 0.5;
            VoidSim.Camera view = VoidSim.fixed(180, 0);
            FallWatch.Call c = FallWatch.judge(new FallWatch.Look(p.body(0), p.body(0), w, KILL, VoidSim.MAX_TICKS,
                    VoidSim.DEADLY, SPRINT, false, false, true, false, false, false, 0,
                    () -> VoidSim.UNLIMITED),
                    (fall, delay) -> p.planner(view, fall, delay), new VoidSave(), now -> false);
            assertTrue(c.plan().sure());
            assertEquals(!blocked, c.plan().clear());
            assertEquals(blocked ? Act.WAIT : Act.THROW, c.act());
        }
    }

    /** Knocked off his island facing another one: until the search is done that one is not taken. */
    @Test
    void noOtherGroundIsClickedWhileTheSearchRuns() {
        VoidWorld other = new VoidWorld().island(297, 304, 12, 20, TOP);
        Player p = new Player(other, 300.5, 0.4, 3.4, 0, 0.3136, 0.3);
        VoidFall.Result fall = VoidFall.follow(p.body(0), 0, other, KILL, VoidSim.MAX_TICKS);
        VoidPearlPlanner search = p.planner(VoidSim.fixed(0, 0), fall, 0);
        search.step(VoidSim.UNLIMITED);
        float yaw = search.best().yaw(), pitch = search.best().pitch();
        p = new Player(other.island(298, 303, -2, 3, TOP), 300.5, 0.4, 3.4, 0, 0.3136, 0.3);
        VoidPearlPlanner now = p.planner(VoidSim.fixed(0, 0), fall, 0);
        assertNotNull(now.check(yaw, pitch), "the view does land him");
        VoidSave.Aim aim = new VoidSave().aim(now, yaw, pitch, VoidSim.SPENT);
        assertNull(aim.at());
        assertFalse(aim.click());
    }

    /** Near the void, one block to throw to: the throw may miss, and until all ground is seen there may be better. */
    @Test
    void aSearchThatIsNotDoneIsNoReasonToTakeAThrowThatMayMiss() {
        int seen = 0;
        VoidWorld w = new VoidWorld().island(300, 301, 8, 9, (int) KILL + 6).island(290, 311, 40, 60, (int) KILL + 1);
        for (int at = 0; at < 400; at++) {
            double above = 3 + at / 20;
            Player p = new Player(w, 300.5, KILL - TOP + above, 10 + at % 20 * 0.5, 0, -0.6, 0);
            VoidSim.Camera view = VoidSim.turning(0, 10);
            VoidSave save = new VoidSave();
            FallWatch.Call c = FallWatch.judge(new FallWatch.Look(p.body(0), p.body(0), w, KILL, VoidSim.MAX_TICKS,
                    VoidSim.DEADLY, SPRINT, false, false, true, false, false, true, 0,
                    () -> VoidSim.SPENT), (fall, delay) -> {
                VoidPearlPlanner search = p.planner(view, fall, delay);
                while (search.best() == null && !search.step(VoidSim.SPENT)) ; // it has just found the first throw
                return search;
            }, save, now -> false);
            if (!save.searching() || c.plan() == null || c.plan().sure()) continue;
            seen++;
            assertEquals(Act.WAIT, c.act(), above + " above the void, " + c.plan());
        }
        assertTrue(seen > 0);
    }
}
