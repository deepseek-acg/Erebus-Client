package dev.erebus.client.module.movement.antivoid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Landing;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pins the pearl planner on flat platforms: reach, earliest landing, side ties, lateness and the time budget. */
class VoidPearlPlannerTest {
    private static final double EYE = 71.62; // feet at 70: eye 1.62 above
    private static final double HOME_X = 0.5, HOME_Z = 0.5;

    /** You standing still in the air with {@code ticksToVoid} ticks left; the turn takes {@code leadTicks}. */
    private record Case(VoidPearlPlanner.Setup setup, int leadTicks) {
        VoidPearlPlanner in(VoidWorld w) {
            return new VoidPearlPlanner(setup, (yaw, pitch) -> leadTicks, w, w, w, -128);
        }
    }

    private static Case setup(int ticksToVoid, int leadTicks, double homeX, double homeZ, List<double[]> enemies) {
        return setup(ticksToVoid, leadTicks, homeX, homeZ, enemies, 40);
    }

    private static Case setup(int ticksToVoid, int leadTicks, double homeX, double homeZ, List<double[]> enemies,
                              int maxFlight) {
        double[] feet = {0.5, EYE - 1.62, 0.5};
        double[][] path = new double[ticksToVoid + 1][];
        Arrays.fill(path, feet);
        return new Case(new VoidPearlPlanner.Setup(path, feet, 1.62, 0.08, ticksToVoid, homeX, homeZ, enemies,
                maxFlight), leadTicks);
    }

    private static Landing plan(Case c, VoidWorld w) {
        VoidPearlPlanner p = c.in(w);
        assertTrue(p.step(Long.MAX_VALUE));
        return p.best();
    }

    @Test
    void findsReachableIsland() {
        VoidWorld w = new VoidWorld().island(12, 17, -3, 3, 70);
        Landing l = plan(setup(60, 4, HOME_X, HOME_Z, List.of()), w);
        assertNotNull(l);
        assertEquals(70.0, l.y(), 1e-9);
        assertTrue(l.x() >= 12 && l.x() < 17, "lands on the island, x = " + l.x());
        assertTrue(l.ticks() >= 6 && l.ticks() <= 25, "flight ticks " + l.ticks());
        // the planned view really lands there from the same setup
        Landing again = setup(60, 4, HOME_X, HOME_Z, List.of()).in(w).check(l.yaw(), l.pitch());
        assertNotNull(again);
        assertTrue(again.sure());
        assertEquals(l.x(), again.x(), 1.5); // you end up where the pearl was a tick before it hit
        assertEquals(l.ticks(), again.ticks());
    }

    @Test
    void prefersEarliest() {
        VoidWorld w = new VoidWorld().island(8, 12, -3, 3, 70).island(20, 24, -3, 3, 70);
        Landing l = plan(setup(60, 4, HOME_X, HOME_Z, List.of()), w);
        assertNotNull(l);
        assertTrue(l.x() < 13, "the nearer island first, x = " + l.x());
    }

    @Test
    void tieGoesToOwnSide() {
        // mirror islands either side, the same flight ticks: home beside the second one (to the left, x negative)
        VoidWorld w = new VoidWorld().island(8, 12, -3, 3, 70).island(-11, -7, -3, 3, 70);
        Landing l = plan(setup(60, 4, -10.5, HOME_Z, List.of()), w);
        assertNotNull(l);
        assertTrue(l.x() < -6, "lands on the island beside home, x = " + l.x());
        // and with home on the other side the choice flips
        Landing other = plan(setup(60, 4, 12.5, HOME_Z, List.of()), w);
        assertNotNull(other);
        assertTrue(other.x() > 6, "x = " + other.x());
    }

    @Test
    void enemiesPushTieAway() {
        VoidWorld w = new VoidWorld().island(8, 12, -3, 3, 70).island(-11, -7, -3, 3, 70);
        // two enemies standing on the right island; home in the middle
        List<double[]> enemies = List.of(new double[]{9.5, 70, 0.5}, new double[]{10.5, 70, 0.5});
        Landing l = plan(setup(60, 4, HOME_X, HOME_Z, enemies), w);
        assertNotNull(l);
        assertTrue(l.x() < -6, "the empty island, x = " + l.x());
    }

    @Test
    void lateLandingRejected() {
        VoidWorld w = new VoidWorld().island(12, 17, -3, 3, 70);
        // the only island needs about 8 ticks of flight: with a lead of 4 and 6 ticks left it can't be done
        assertNull(plan(setup(6, 4, HOME_X, HOME_Z, List.of()), w));
        // with time to spare the same island is chosen
        assertNotNull(plan(setup(20, 4, HOME_X, HOME_Z, List.of()), w));
        // the pearl range caps the flight too
        assertNull(plan(setup(60, 4, HOME_X, HOME_Z, List.of(), 3), w));
    }

    @Test
    void budgetIsRespected() {
        VoidWorld w = new VoidWorld().island(12, 17, -3, 3, 70).island(20, 24, -3, 3, 70);
        VoidPearlPlanner budgeted = setup(60, 4, HOME_X, HOME_Z, List.of()).in(w);
        int calls = 1;
        while (!budgeted.step(0)) { // the least a call may do: one piece of the search
            calls++;
            assertTrue(calls < 100_000, "the budgeted search must finish");
        }
        assertTrue(calls > 1);
        // cut into pieces or not, the same throw
        assertEquals(plan(setup(60, 4, HOME_X, HOME_Z, List.of()), w), budgeted.best());
    }

    @Test
    void theSearchIsCheap() {
        // two islands with 60 tops, a flat and a high throw to each, five flights to be sure of one: only the few that
        // could be the best are flown. The old search over every view asked the world 66,000 times and more.
        VoidWorld w = new VoidWorld().island(12, 17, -3, 3, 70).island(20, 24, -3, 3, 70);
        assertNotNull(plan(setup(60, 4, HOME_X, HOME_Z, List.of()), w));
        assertTrue(w.hits < 1500, "asked the world " + w.hits + " times");
        // and with nothing in reach it asks nothing
        VoidWorld far = new VoidWorld().island(90, 95, -3, 3, 70);
        assertNull(plan(setup(60, 4, HOME_X, HOME_Z, List.of()), far));
        assertEquals(0, far.hits);
    }

    @Test
    void groundAboveIsReachedWithAHighThrow() {
        // 9 blocks below the top of an island: only a throw up and over its edge gets there
        VoidWorld w = new VoidWorld().island(22, 30, -3, 3, 79);
        Landing l = plan(setup(60, 2, HOME_X, HOME_Z, List.of()), w);
        assertNotNull(l);
        assertTrue(l.pitch() < -20, "pitch " + l.pitch());
    }

    @Test
    void theThrowIsMadeFromWhereTheTurnEnds() {
        // falling fast beside the ground you left: the view solved for after the turn differs from the one for now
        VoidWorld w = new VoidWorld().island(12, 17, -3, 3, 70);
        double[][] path = new double[61][];
        for (int t = 0; t <= 60; t++) path[t] = new double[]{0.5, 70 - 0.5 * t, 0.5};
        VoidPearlPlanner.Setup s = new VoidPearlPlanner.Setup(path, new double[]{0.5, 70.5, 0.5}, 1.62, 0.08, 60,
                HOME_X, HOME_Z, List.of(), 40);
        VoidPearlPlanner now = new VoidPearlPlanner(s, (yaw, pitch) -> 0, w, w, w, -128);
        VoidPearlPlanner late = new VoidPearlPlanner(s, (yaw, pitch) -> 5, w, w, w, -128);
        now.step(Long.MAX_VALUE);
        late.step(Long.MAX_VALUE);
        assertNotNull(now.best());
        assertNotNull(late.best());
        assertEquals(5, late.best().turn());
        assertTrue(late.best().pitch() < now.best().pitch() - 3, "from lower down it has to go higher");
        // aimed at again with the turn starting later, or not at all once it no longer reaches
        assertNotNull(now.again(now.best(), 2));
        assertNull(now.again(now.best(), 50));
    }

    @Test
    void aPearlAgainstTheSideOfAnIslandIsNoLanding() {
        VoidWorld thick = new VoidWorld(20).island(12, 17, -3, 3, 70);
        VoidPearlPlanner p = setup(60, 0, HOME_X, HOME_Z, List.of()).in(thick);
        Landing top = plan(setup(60, 0, HOME_X, HOME_Z, List.of()), thick);
        assertNotNull(p.check(top.yaw(), top.pitch()));
        assertNull(p.check(-90, 20), "beside the island you fall on");
        // a ledge just below catches you there, one far below does not
        assertNotNull(setup(60, 0, HOME_X, HOME_Z, List.of()).in(new VoidWorld(20).island(12, 17, -3, 3, 70)
                .part(9, 61, -3, 12, 62, 3)).check(-90, 20));
        assertNull(setup(60, 0, HOME_X, HOME_Z, List.of()).in(new VoidWorld(20).island(12, 17, -3, 3, 70)
                .part(9, 53, -3, 12, 54, 3)).check(-90, 20));
    }

    /** One block to land on, so no throw is sure: the search goes on for a better one while there is time. */
    @Test
    void anUnsureThrowDoesNotWaitForTheSearchPastItsLastTick() {
        VoidWorld w = new VoidWorld().island(12, 13, 0, 1, 70);
        Landing only = plan(setup(60, 0, HOME_X, HOME_Z, List.of()), w);
        assertTrue(only != null && !only.sure());
        assertTrue(givenWhileSearching(setup(only.ticks() + 1, 0, HOME_X, HOME_Z, List.of()).in(w)));
        assertFalse(givenWhileSearching(setup(60, 0, HOME_X, HOME_Z, List.of()).in(w)));
    }

    private static boolean givenWhileSearching(VoidPearlPlanner now) {
        VoidSave save = new VoidSave();
        while (!now.finished()) {
            if (save.plan(now, 0) != null && !now.finished()) return true;
        }
        return false;
    }

    /** Off the planned view, on one that may miss just as much: worth a click only on the last tick. */
    @Test
    void aViewThatMayMissIsTakenOnlyWhenThePlannedThrowIsNoBetterLater() {
        VoidWorld w = new VoidWorld().island(12, 13, 0, 1, 70);
        Landing only = plan(setup(60, 1, HOME_X, HOME_Z, List.of()), w);
        VoidPearlPlanner last = setup(only.ticks() + 2, 1, HOME_X, HOME_Z, List.of()).in(w);
        float yaw = only.yaw();
        for (float off = 1.1f; yaw == only.yaw() && off < 6; off += 0.1f) {
            for (float side : new float[]{-off, off}) {
                Landing here = last.check(only.yaw() + side, only.pitch());
                if (here != null && here.odds() >= only.odds()) yaw = only.yaw() + side;
            }
        }
        assertTrue(yaw != only.yaw() && !last.check(yaw, only.pitch()).sure());
        assertTrue(new VoidSave().aim(last, yaw, only.pitch(), Long.MAX_VALUE).click());
        VoidPearlPlanner early = setup(60, 1, HOME_X, HOME_Z, List.of()).in(w);
        assertFalse(new VoidSave().aim(early, yaw, only.pitch(), Long.MAX_VALUE).click());
    }
}
