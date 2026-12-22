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
            return new VoidPearlPlanner(setup, (yaw, pitch) -> leadTicks, w, w, w, w, -128);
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
        assertTrue(p.step(VoidSim.UNLIMITED));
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
        while (!budgeted.step(VoidSim.SPENT)) { // the least a call may do: one piece of the search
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
        VoidPearlPlanner now = new VoidPearlPlanner(s, (yaw, pitch) -> 0, w, w, w, w, -128);
        VoidPearlPlanner late = new VoidPearlPlanner(s, (yaw, pitch) -> 5, w, w, w, w, -128);
        now.step(VoidSim.UNLIMITED);
        late.step(VoidSim.UNLIMITED);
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
            if (save.plan(now, VoidSim.SPENT) != null && !now.finished()) return true;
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
        assertTrue(new VoidSave().aim(last, yaw, only.pitch(), VoidSim.UNLIMITED).click());
        VoidPearlPlanner early = setup(60, 1, HOME_X, HOME_Z, List.of()).in(w);
        assertFalse(new VoidSave().aim(early, yaw, only.pitch(), VoidSim.UNLIMITED).click());
    }

    /** All but there on the last tick: a view that only may save him is better than none. */
    @Test
    void theLastTickTakesAViewThatMayMissInPlaceOfASureThrow() {
        VoidWorld w = new VoidWorld().island(12, 17, -3, 3, 70);
        int end = 60;
        while (plan(setup(end - 1, 0, HOME_X, HOME_Z, List.of()), w).good()) end--;
        Landing sure = plan(setup(end, 0, HOME_X, HOME_Z, List.of()), w);
        VoidPearlPlanner last = setup(end, 0, HOME_X, HOME_Z, List.of()).in(w);
        int tried = 0;
        for (float off = -20; off < 20; off += 0.1f) {
            Landing here = last.check(sure.yaw() + off, sure.pitch());
            if (here == null || here.odds() > 7) continue;
            tried++;
            assertTrue(new VoidSave().aim(last, sure.yaw() + off, sure.pitch(), VoidSim.UNLIMITED).click());
            VoidPearlPlanner early = setup(60, 0, HOME_X, HOME_Z, List.of()).in(w);
            assertFalse(new VoidSave().aim(early, sure.yaw() + off, sure.pitch(), VoidSim.UNLIMITED).click());
        }
        assertTrue(tried > 0);
    }

    /** The island's near edge is the soonest landing, a few blocks in there is room for a speed that is a move off. */
    @Test
    void theSpotWithMoreRoomOfTheSameGroundWins() {
        VoidWorld w = new VoidWorld().island(12, 34, -3, 4, 70);
        VoidPearlPlanner p = falling(60, 0.3).in(w);
        Landing l = roomiest(p), soonest = at(p, 13.5), deep = at(p, 22.5);
        assertTrue(soonest.sure() && l.room() > soonest.room(), "room " + l.room() + " and " + soonest.room());
        assertTrue(l.time() > soonest.time() && l.time() <= soonest.time() + VoidPearlPlanner.DEEPER_TICKS,
                l + " and " + soonest);
        // further in there would be more, but it takes too long
        assertTrue(deep.room() > l.room() && deep.time() > soonest.time() + VoidPearlPlanner.DEEPER_TICKS,
                deep + " and " + l);
        // with an enemy a few blocks in, no room is worth going near him
        double[] enemy = {21.5, 70, 0.5};
        Landing wary = roomiest(falling(60, 0.3, List.of(enemy)).in(w));
        assertTrue(wary.sure() && Math.hypot(wary.x() - enemy[0], wary.z() - enemy[2]) > 6, "planned " + wary);
        // ground narrower than the error of a lost move: the best there is
        assertNotNull(roomiest(falling(60, 0.3).in(new VoidWorld().island(12, 14, -3, 4, 70))));
    }

    /** A throw that will do is given at once, and moved to a spot with more room while the camera turns. */
    @Test
    void theTurnMovesTheThrowToWhereThereIsMoreRoom() {
        VoidWorld w = new VoidWorld().island(12, 34, -3, 4, 70);
        VoidPearlPlanner.Setup s = falling(60, 0.3).setup();
        VoidPearlPlanner now = falling(60, 0.3).in(w);
        while (now.best() == null || !now.best().good()) now.step(VoidSim.SPENT);
        VoidSave save = new VoidSave();
        Landing known = save.plan(now, VoidSim.SPENT);
        assertTrue(known.good() && !now.finished());
        VoidPearlPlanner next = new Case(new VoidPearlPlanner.Setup(Arrays.copyOfRange(s.path(), 1, 61), s.path()[0],
                1.62, 0.08, 59, HOME_X, HOME_Z, List.of(), 40), 0).in(w);
        Landing deeper = save.aim(next, 0, 0, VoidSim.UNLIMITED).at();
        assertTrue(deeper.room() > next.counted(next.again(known, 0)).room());
    }

    /** Room is counted when it comes to aiming: not on a tick that waits. A tick that has planned plans no more. */
    @Test
    void whatATickNeedsIsLookedUpOnce() {
        VoidWorld w = new VoidWorld().island(12, 34, -3, 4, 70);
        VoidPearlPlanner now = falling(60, 0.3).in(w);
        VoidSave save = new VoidSave();
        Landing l = save.plan(now, VoidSim.UNLIMITED);
        assertEquals(0, l.room());
        int asked = w.hits;
        assertNull(now.check(0, 80));
        now.counted(l);
        int once = w.hits - asked;
        asked = w.hits;
        save.aim(now, 0, 80, VoidSim.SPENT);
        assertEquals(once, w.hits - asked);
        asked = w.hits;
        now.again(l, 0);
        once = w.hits - asked;
        asked = w.hits;
        assertNotNull(save.plan(falling(60, 0.3).in(w), VoidSim.UNLIMITED));
        assertEquals(once, w.hits - asked);
    }

    private static Landing roomiest(VoidPearlPlanner p) {
        assertTrue(p.step(VoidSim.UNLIMITED));
        return p.roomier(p.best(), VoidSim.UNLIMITED);
    }

    private static Landing at(VoidPearlPlanner p, double x) {
        return p.counted(p.again(new Landing(0, 0, x, 70, 0.5, 0, 0, 0, true, 0), 0));
    }

    @Test
    void roomDoesNotTakeYouToOtherGround() {
        // a ledge three deep, and right behind it across a gap an island with all the room there is
        VoidWorld w = new VoidWorld().island(12, 15, -3, 4, 70).island(16, 30, -3, 4, 70);
        VoidPearlPlanner p = falling(60, 0.3).in(w);
        Landing l = roomiest(p);
        assertTrue(l.x() < 15 && l.room() > 0 && !l.roomy(), "planned " + l);
    }

    /** On its way to the planned view the camera passes others that land for sure, but only just. */
    @Test
    void theClickDuringTheTurnNeedsTheRoomOfThePlannedLanding() {
        VoidWorld w = new VoidWorld().island(12, 24, -3, 4, 70);
        VoidPearlPlanner p = new VoidPearlPlanner(falling(60, 0.1).setup(), (yaw, pitch) -> 1, w, w, w, w, -128);
        Landing planned = roomiest(p);
        int close = 0;
        for (float pitch = planned.pitch(); pitch < planned.pitch() + 15; pitch += 0.1f) {
            Landing here = p.check(planned.yaw(), pitch);
            if (here == null || !here.good() || VoidSave.off(planned, planned.yaw(), pitch) < 1) continue;
            int room = p.counted(here).room();
            if (room < planned.room()) close++;
            assertEquals(room >= planned.room() && here.time() <= planned.time(),
                    new VoidSave().aim(p, planned.yaw(), pitch, VoidSim.UNLIMITED).click(),
                    "at " + here + " planned " + planned);
        }
        assertTrue(close > 0, "no view too close to the edge was tried");
    }

    /** Right above the ground everything soon is a view on it: a high throw does it unless there is no time for one. */
    @Test
    void aBlockInReachIsAimedAtOnlyWithNoClearViewInTime() {
        VoidWorld w = new VoidWorld().island(-1, 12, -1, 2, 68);
        Landing l = plan(setup(60, 0, HOME_X, HOME_Z, List.of()), w);
        assertTrue(l.good(), "planned " + l);
        Landing soon = plan(setup(60, 0, HOME_X, HOME_Z, List.of(), 3), w);
        assertTrue(soon.sure() && !soon.clear(), "planned " + soon);
        // it may be all there is: given, but not before the search is done
        VoidSave save = new VoidSave();
        assertEquals(soon, save.plan(setup(60, 0, HOME_X, HOME_Z, List.of(), 3).in(w), VoidSim.UNLIMITED));
        assertFalse(givenWhileSearching(setup(60, 0, HOME_X, HOME_Z, List.of(), 3).in(w)));
    }

    @Test
    void aBlockThatWouldTakeTheClickIsNeverAimedAt() {
        VoidWorld open = new VoidWorld().island(-1, 2, -1, 2, 68);
        VoidWorld chest = new VoidWorld().island(-1, 2, -1, 2, 68).chest(0, 68, 0);
        Case c = setup(60, 0, HOME_X, HOME_Z, List.of(), 6);
        assertNotNull(c.in(open).check(0, 85));
        assertNull(c.in(chest).check(0, 85));
        VoidPearlPlanner p = c.in(chest);
        p.step(VoidSim.UNLIMITED);
        Landing l = p.best();
        assertTrue(l == null || chest.along(0.5, EYE, 0.5, l.yaw(), l.pitch()) != VoidPearlPlanner.Sight.USED);
    }

    /** You falling at {@code speed} blocks a tick past the height of the ground. */
    private static Case falling(int ticksToVoid, double speed) {
        return falling(ticksToVoid, speed, List.of());
    }

    private static Case falling(int ticksToVoid, double speed, List<double[]> enemies) {
        double[][] path = new double[ticksToVoid + 1][];
        double y = EYE - 1.62, v = -speed;
        for (int t = 0; t <= ticksToVoid; t++) {
            path[t] = new double[]{0.5, y, 0.5};
            y += v;
            v = (v - 0.08) * 0.98;
        }
        double[] before = {0.5, EYE - 1.62 + speed / 0.98 - 0.08, 0.5};
        return new Case(new VoidPearlPlanner.Setup(path, before, 1.62, 0.08, ticksToVoid, HOME_X, HOME_Z, enemies,
                40), 0);
    }
}
