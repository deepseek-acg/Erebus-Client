package dev.erebus.client.module.movement.elytra;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the route shape, the follower that walks it, and the lawnmower lanes of an area. */
class RouteTest {
    private static Route.Node n(double x, double z) {
        return new Route.Node(x, 64, z);
    }

    // -------------------------------------------------------------------------------------------- Route

    @Test
    void theHighestGroundAheadComesFromTheRouteItself() {
        Route route = Route.of(new Route.Node(0, 64, 0), new Route.Node(40, 64, 0),
                new Route.Node(80, 90, 0), new Route.Node(120, 64, 0));
        RouteFollower follower = new RouteFollower(route);
        follower.steer3(0, 0, 2, 20);
        assertEquals(64, follower.highestAhead(30), 1e-9); // only the near, low stretch is inside the window
        assertEquals(90, follower.highestAhead(200), 1e-9); // the hill 80 blocks out is known long before the nose
    }

    @Test
    void lengthIsGroundDistance() {
        Route route = Route.of(n(0, 0), n(3, 4), n(3, 14));
        assertEquals(15, route.length(), 1e-9);
        assertEquals(3, route.size());
        assertEquals(0, route.first().x());
        assertEquals(14, route.last().z());
    }

    @Test
    void emptyAndSingleNodeRoutesAreSafe() {
        Route empty = Route.empty();
        assertTrue(empty.isEmpty());
        assertEquals(0, empty.length(), 1e-9);

        Route one = Route.of(n(7, 9));
        assertFalse(one.isEmpty());
        assertEquals(7, one.first().x(), 1e-9);
        assertEquals(0, one.length(), 1e-9);
    }

    @Test
    void resamplingAddsEvenPointsAndKeepsTheEnds() {
        Route route = Route.of(n(0, 0), n(30, 0)).resampled(8);
        assertEquals(0, route.first().x(), 1e-9);
        assertEquals(30, route.last().x(), 1e-9);
        assertEquals(5, route.size()); // 30 / 8 = 3.75 -> four equal steps
        for (int i = 1; i < route.size(); i++) {
            double gap = route.nodes().get(i - 1).horizontalDistance(route.nodes().get(i));
            assertTrue(gap <= 8 + 1e-9, "step " + i + " is " + gap);
        }
        assertEquals(7.5, route.nodes().get(1).x(), 1e-9);
        assertEquals(15, route.nodes().get(2).x(), 1e-9);
    }

    @Test
    void resamplingKeepsTheCornersExactly() {
        Route route = Route.of(n(0, 0), n(0, 10), n(10, 10)).resampled(6);
        assertEquals(5, route.size()); // 10 -> two 5-block steps, twice
        assertTrue(containsExactly(route, 0, 10), "the corner survives as a node");
        assertEquals(10, route.last().x(), 1e-9);
        assertEquals(10, route.last().z(), 1e-9);
    }

    @Test
    void resamplingLeavesRepeatedPointsAndBadSpacingsAlone() {
        Route repeated = Route.of(n(5, 5), n(5, 5)).resampled(8);
        assertEquals(2, repeated.size());
        assertEquals(5, repeated.last().x(), 1e-9);

        Route two = Route.of(n(0, 0), n(30, 0));
        assertEquals(2, two.resampled(0).size());
        assertEquals(2, two.resampled(-4).size());
        assertEquals(2, two.resampled(Double.NaN).size());
        assertEquals(2, two.resampled(Double.POSITIVE_INFINITY).size());
        assertEquals(30, two.resampled(0).last().x(), 1e-9);
    }

    @Test
    void resamplingHasAnUpperBound() {
        // a mistyped spacing must not build millions of points
        Route route = Route.of(n(0, 0), n(1000, 0)).resampled(1e-6);
        assertTrue(route.size() <= 10_001, "size " + route.size());
        assertEquals(1000, route.last().x(), 1e-9);
    }

    // -------------------------------------------------------------------------------------------- RouteFollower

    @Test
    void theFollowerStartsAtTheBeginningOfTheLine() {
        RouteFollower follower = new RouteFollower(Route.of(n(0, 0), n(100, 0), n(100, 100)));
        double[] steer = follower.steer3(0, -50, 4, 24); // behind the start, 50 blocks out
        assertEquals(24, steer[0], 1e-9, "a drawn path is followed from its beginning, looking ahead along it");
        assertEquals(0, steer[2], 1e-9);
        assertEquals(1, follower.index());
    }

    @Test
    void nodesArePassedWhenPassed() {
        RouteFollower follower = new RouteFollower(Route.of(n(0, 0), n(20, 0), n(20, 20)));
        follower.steer3(1, 1, 4, 0);
        assertEquals(1, follower.index());
        follower.steer3(20, 1, 4, 0);
        assertEquals(2, follower.index());
        assertTrue(follower.finished(20, 20, 1));
    }

    @Test
    void lookaheadWalksTheLine() {
        RouteFollower follower = new RouteFollower(Route.of(n(0, 0), n(10, 0), n(20, 0)));
        double[] steer = follower.steer3(0, 0, 1, 15);
        assertEquals(15, steer[0], 1e-9, "ten to the next node, five past it");
        assertEquals(0, steer[2], 1e-9);
        assertEquals(64, steer[1], 1e-9, "height is carried along the segment too");
    }

    @Test
    void lookaheadRoundsACorner() {
        RouteFollower follower = new RouteFollower(Route.of(n(0, 0), n(0, 10), n(10, 10)));
        double[] steer = follower.steer3(0, 0, 0.5, 15);
        assertEquals(5, steer[0], 1e-9);
        assertEquals(10, steer[2], 1e-9);
    }

    @Test
    void aCutCornerIsNotCircledBackTo() {
        // the lookahead cuts corners, so a flier can be well past one without ever touching it
        RouteFollower follower = new RouteFollower(Route.of(n(0, 0), n(0, 100), n(100, 100)));
        follower.steer3(0, 0, 4, 0); // past the first node
        assertEquals(1, follower.index());
        double[] steer = follower.steer3(30, 100, 4, 0); // 30 along the leg after the corner
        assertEquals(2, follower.index(), "the corner is behind, not a place to turn back to");
        assertEquals(30, steer[0], 1e-9, "the nearest point on the line, which the flier is on");
    }

    @Test
    void runningWideOfTheLineKeepsTheAimAhead() {
        // the real failure mode: an elytra 30 blocks off to the side of a corner it has already passed. The old
        // lateral corridor test froze the progress here and pointed the nose back at the corner.
        RouteFollower follower = new RouteFollower(Route.of(n(0, 0), n(0, 100), n(100, 100)));
        follower.steer3(0, 0, 4, 0);
        double[] steer = follower.steer3(30, 130, 4, 24);
        assertEquals(2, follower.index(), "past the corner along the route, so the corner is behind");
        assertEquals(54, steer[0], 1e-9, "and the aim is ahead along the leg, not back at the corner");
        assertEquals(100, steer[2], 1e-9);
    }

    @Test
    void aLateralOffsetDoesNotFreezeProgress() {
        // 10 blocks beside a long straight line: the aim must keep moving along it, never back to a passed node
        RouteFollower follower = new RouteFollower(Route.of(n(0, 0), n(200, 0)).resampled(8));
        double[] steer = follower.steer3(30, 10, 4, 24);
        assertTrue(follower.index() > 2, "nodes behind it are passed, index " + follower.index());
        assertEquals(54, steer[0], 1e-9);
        assertEquals(0, steer[2], 1e-9);
        double[] later = follower.steer3(60, 10, 4, 24);
        assertTrue(follower.index() > 7, "still advancing, index " + follower.index());
        assertEquals(84, later[0], 1e-9);
    }

    @Test
    void remainingFollowsTheLine() {
        RouteFollower follower = new RouteFollower(Route.of(n(0, 0), n(10, 0), n(10, 10)));
        assertEquals(20, follower.remaining(0, 0), 1e-9);
        follower.steer3(0, 0, 1, 0);
        assertEquals(20, follower.remaining(0, 0), 1e-9);
        follower.steer3(10, 0, 1, 0);
        assertEquals(10, follower.remaining(10, 0), 1e-9);
        assertEquals(0.5, follower.progress(10, 0), 1e-9, "half the line is behind");
        assertEquals(0, follower.remaining(10, 10), 1e-9);
        assertEquals(1, follower.progress(10, 10), 1e-9);
    }

    @Test
    void finishedOnlyAtTheEnd() {
        Route route = Route.of(n(0, 0), n(100, 0), n(100, 100));
        RouteFollower follower = new RouteFollower(route);
        assertFalse(follower.finished(100, 100, 4), "standing on the last node doesn't skip the route");
        follower.steer3(0, 0, 4, 0);
        assertFalse(follower.finished(0, 0, 4));
        follower.steer3(100, 0, 4, 0);
        assertTrue(follower.finished(100, 90, 10));
        assertFalse(follower.finished(100, 50, 10));
    }

    @Test
    void emptyAndSingleNodeFollowersAreSafe() {
        RouteFollower empty = new RouteFollower(Route.empty());
        assertTrue(empty.finished(0, 0, 1));
        assertEquals(0, empty.remaining(0, 0), 1e-9);
        double[] at = empty.steer3(3, 4, 4, 24);
        assertEquals(3, at[0], 1e-9);
        assertEquals(4, at[2], 1e-9);

        RouteFollower single = new RouteFollower(Route.of(n(10, 10)));
        assertEquals(10, single.steer3(0, 0, 1, 5)[0], 1e-9);
        assertFalse(single.finished(0, 0, 2));
        assertTrue(single.finished(11, 10, 2));
    }

    // -------------------------------------------------------------------------------------------- AreaSweep

    @Test
    void lanesZigzagWithoutJumps() {
        Route route = AreaSweep.rectangle(0, 0, 100, 100, 32, AreaSweep.Axis.ALONG_X, 64, 0, 0);
        assertEquals(10, route.size()); // five lanes of two ends
        List<Double> across = new ArrayList<>();
        for (int i = 0; i < route.size(); i += 2) across.add(route.nodes().get(i).z());
        assertEquals(List.of(0.0, 32.0, 64.0, 96.0, 100.0), across);
        for (int i = 0; i + 2 < route.size(); i += 2) {
            Route.Node end = route.nodes().get(i + 1), nextStart = route.nodes().get(i + 2);
            assertEquals(end.x(), nextStart.x(), 1e-9, "the next lane starts where the last one finished");
            assertTrue(nextStart.z() > end.z());
        }
        for (Route.Node node : route.nodes()) {
            assertTrue(node.x() >= 0 && node.x() <= 100, "inside the rectangle");
            assertTrue(node.z() >= 0 && node.z() <= 100, "inside the rectangle");
            assertEquals(64, node.y(), 1e-9, "the height is carried on every node");
        }
    }

    @Test
    void theSweepStartsAtTheNearestCorner() {
        Route route = AreaSweep.rectangle(0, 0, 100, 100, 32, AreaSweep.Axis.ALONG_X, 64, 100, 100);
        assertEquals(100, route.first().z(), 1e-9, "the far lane comes first");
        assertEquals(100, route.first().x(), 1e-9, "from the end nearest the player");
        assertEquals(0, route.nodes().get(1).x(), 1e-9, "and runs across it");
    }

    @Test
    void lanesCanRunTheOtherWay() {
        Route route = AreaSweep.rectangle(0, 0, 40, 100, 20, AreaSweep.Axis.ALONG_Z, 64, 0, 0);
        assertEquals(6, route.size()); // x = 0, 20, 40
        assertEquals(0, route.first().x(), 1e-9);
        assertEquals(0, route.first().z(), 1e-9);
        assertEquals(100, route.nodes().get(1).z(), 1e-9);
        assertEquals(20, route.nodes().get(2).x(), 1e-9);
        assertEquals(route.nodes().get(1).z(), route.nodes().get(2).z(), 1e-9, "connected across the lane");
        assertEquals(route.nodes().get(3).z(), route.nodes().get(4).z(), 1e-9);
    }

    @Test
    void tinyAreasStillMakeARoute() {
        Route point = AreaSweep.rectangle(5, 5, 5, 5, 32, AreaSweep.Axis.ALONG_X, 64, 0, 0);
        assertEquals(2, point.size());
        assertEquals(5, point.first().x(), 1e-9);
        assertEquals(5, point.last().x(), 1e-9);

        Route thin = AreaSweep.rectangle(0, 0, 1, 1, 32, AreaSweep.Axis.ALONG_X, 64, 0, 0);
        assertEquals(4, thin.size()); // both edges get a lane
        for (Route.Node node : thin.nodes()) assertTrue(node.x() <= 1 && node.z() <= 1);

        Route wide = AreaSweep.rectangle(0, 0, 10, 10, 100, AreaSweep.Axis.ALONG_X, 64, 0, 0);
        assertEquals(4, wide.size());
        assertTrue(wide.nodes().get(0).z() == 0 && wide.nodes().get(2).z() == 10);
    }

    @Test
    void spacingIsAtLeastOneBlockAndLanesAreCapped() {
        Route fine = AreaSweep.rectangle(0, 0, 3, 3, 0, AreaSweep.Axis.ALONG_X, 64, 0, 0);
        assertEquals(8, fine.size()); // 0, 1, 2, 3

        Route huge = AreaSweep.rectangle(0, 0, 100_000, 100_000, 4, AreaSweep.Axis.ALONG_X, 64, 0, 0);
        assertTrue(huge.size() <= 2049 * 2, "size " + huge.size());
        assertEquals(100_000, huge.last().z(), 1e-6, "the far edge is still covered");
    }

    private static boolean containsExactly(Route route, double x, double z) {
        for (Route.Node node : route.nodes()) {
            if (Math.abs(node.x() - x) < 1e-9 && Math.abs(node.z() - z) < 1e-9) return true;
        }
        return false;
    }
}
