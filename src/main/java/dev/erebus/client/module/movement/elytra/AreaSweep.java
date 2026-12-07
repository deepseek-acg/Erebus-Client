package dev.erebus.client.module.movement.elytra;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Turns a rectangle into the back-and-forth lanes of a lawnmower sweep: down one lane, across, back along the next.
 * Every lane starts where the last one ended, so the route has no jumps.
 */
public final class AreaSweep {
    /** Which way the lanes run. {@code ALONG_X} lanes go east-west and are stepped north-south. */
    public enum Axis {
        ALONG_X, ALONG_Z
    }

    /** Most lanes one sweep may have: a huge area at a fine spacing covers with wider lanes instead of stalling. */
    private static final int MAX_LANES = 2048;

    private AreaSweep() {
    }

    /**
     * The sweep over the rectangle from (x1, z1) to (x2, z2).
     *
     * <p>The lanes start at the edge nearest the player and are walked towards the far one, and each lane starts at
     * the end nearest the player, so the flight begins at the closest corner. Both edges always get a lane, however
     * the spacing falls, and lanes are evenly spaced up to {@link #MAX_LANES} (then wider than asked for, so the
     * whole area is still covered).
     *
     * @param spacing how far apart the lanes are, over the ground; clamped to at least one block
     * @param axis    the direction the lanes run
     * @param y       the height to put on every node (the module adds its clearance)
     * @param startX  where the player is, so the sweep starts at the corner nearest them
     * @param startZ  where the player is
     */
    public static Route rectangle(double x1, double z1, double x2, double z2, double spacing, Axis axis, double y,
                                  double startX, double startZ) {
        double minX = Math.min(x1, x2), maxX = Math.max(x1, x2);
        double minZ = Math.min(z1, z2), maxZ = Math.max(z1, z2);
        boolean alongX = axis != Axis.ALONG_Z;
        double alongMin = alongX ? minX : minZ, alongMax = alongX ? maxX : maxZ;
        double acrossMin = alongX ? minZ : minX, acrossMax = alongX ? maxZ : maxX;
        double startAlong = alongX ? startX : startZ, startAcross = alongX ? startZ : startX;

        double extent = acrossMax - acrossMin;
        double lane = spacing > 0 && Double.isFinite(spacing) ? Math.max(1, spacing) : 1;
        int count = (int) Math.ceil(extent / lane);
        if (count > MAX_LANES) { // too many lanes to build: widen them, so the whole area is still covered
            count = MAX_LANES;
            lane = extent / MAX_LANES;
        }
        List<Double> lanes = new ArrayList<>(count + 1);
        for (int i = 0; i <= count; i++) lanes.add(Math.min(acrossMax, acrossMin + i * lane));

        // start at the lane nearest the player, not always the low one
        if (startAcross > (acrossMin + acrossMax) / 2) Collections.reverse(lanes);

        List<Route.Node> out = new ArrayList<>(lanes.size() * 2);
        // the first lane starts at the end nearest the player; every later one starts where the last one finished
        boolean atLow = Math.abs(startAlong - alongMin) <= Math.abs(startAlong - alongMax);
        for (double across : lanes) {
            double from = atLow ? alongMin : alongMax;
            double to = atLow ? alongMax : alongMin;
            out.add(alongX ? new Route.Node(from, y, across) : new Route.Node(across, y, from));
            out.add(alongX ? new Route.Node(to, y, across) : new Route.Node(across, y, to));
            atLow = !atLow;
        }
        return new Route(out);
    }
}
