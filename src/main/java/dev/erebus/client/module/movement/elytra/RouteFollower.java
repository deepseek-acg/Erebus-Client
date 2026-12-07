package dev.erebus.client.module.movement.elytra;

/**
 * Walks a {@link Route} as the player flies it: keeps how far along the line the player has got, hands back a point
 * further along it to steer at, and says when the end has been reached.
 *
 * <p>Progress is measured by projecting the player onto the line rather than by touching each node. An elytra cuts
 * corners and runs wide of the line, and a follower that waited for a corner to be touched would turn back to one
 * already behind it. The segment it is on never goes back, so being knocked off the line doesn't undo the trip.
 *
 * <p>No Minecraft types: the player's position is passed in, so the whole thing can be tested on its own.
 */
public final class RouteFollower {
    private final Route route;
    private final double length;
    /** The segment being flown: from node {@code segment} to node {@code segment + 1}. */
    private int segment;
    /** Ground distance along the route to the start of {@code segment}. */
    private double base;

    public RouteFollower(Route route) {
        this.route = route;
        this.length = route.length();
        reset();
    }

    public Route route() {
        return route;
    }

    /** Starts the route again from its first node. */
    public void reset() {
        segment = 0;
        base = 0;
    }

    /** The index of the node the line is heading to (the far end of the current segment). */
    public int index() {
        if (route.size() < 2) return 0;
        return Math.min(route.size() - 1, segment + 1);
    }

    /**
     * The point to steer at: {@code lookahead} blocks further along the line than the player, so the nose points at
     * where the route goes rather than at the next corner. Returns {x, y, z}.
     *
     * <p>{@code advanceRadius} is only how close the player has to come to a node for it to count as reached without
     * being passed; passing it is measured along the line, so a wide line doesn't trap the follower.
     */
    public double[] steer3(double px, double pz, double advanceRadius, double lookahead) {
        int n = route.size();
        if (n == 0) return new double[]{px, 0, pz};
        if (n == 1) {
            Route.Node only = route.first();
            return new double[]{only.x(), only.y(), only.z()};
        }
        advance(px, pz, advanceRadius);

        Route.Node a = route.nodes().get(segment), b = route.nodes().get(segment + 1);
        double dx = b.x() - a.x(), dz = b.z() - a.z();
        double len2 = dx * dx + dz * dz;
        double len = Math.sqrt(len2);
        double t = len2 < 1e-9 ? 0 : clamp(((px - a.x()) * dx + (pz - a.z()) * dz) / len2);
        double lx = a.x() + dx * t, ly = a.y() + (b.y() - a.y()) * t, lz = a.z() + dz * t;

        double left = lookahead;
        double toEnd = (1 - t) * len;
        int i = segment;
        while (left > 0 && i < n - 1) {
            if (left <= toEnd) { // still inside this segment
                double u = len < 1e-9 ? 1 : t + left / len;
                lx = a.x() + (b.x() - a.x()) * u;
                ly = a.y() + (b.y() - a.y()) * u;
                lz = a.z() + (b.z() - a.z()) * u;
                break;
            }
            left -= toEnd;
            lx = b.x();
            ly = b.y();
            lz = b.z();
            i++;
            if (i >= n - 1) break;
            a = route.nodes().get(i);
            b = route.nodes().get(i + 1);
            len = a.horizontalDistance(b);
            toEnd = len;
            t = 0;
        }
        return new double[]{lx, ly, lz};
    }

    /** Steps over segments the player has flown past, or is right at the end of. */
    private void advance(double px, double pz, double advanceRadius) {
        int n = route.size();
        while (segment < n - 2) {
            Route.Node a = route.nodes().get(segment), b = route.nodes().get(segment + 1);
            double dx = b.x() - a.x(), dz = b.z() - a.z();
            double len2 = dx * dx + dz * dz;
            double t = len2 < 1e-9 ? 1 : ((px - a.x()) * dx + (pz - a.z()) * dz) / len2;
            boolean passed = t >= 1;
            boolean at = Math.hypot(px - b.x(), pz - b.z()) <= advanceRadius;
            if (!passed && !at) break;
            base += Math.sqrt(len2);
            segment++;
        }
    }

    /** Ground distance along the route the player has got, by projecting onto the current segment. */
    private double projectionAlong(double px, double pz) {
        if (route.size() < 2) return 0;
        Route.Node a = route.nodes().get(segment), b = route.nodes().get(segment + 1);
        double dx = b.x() - a.x(), dz = b.z() - a.z();
        double len2 = dx * dx + dz * dz;
        double t = len2 < 1e-9 ? 1 : clamp(((px - a.x()) * dx + (pz - a.z()) * dz) / len2);
        return base + t * Math.sqrt(len2);
    }

    /** Ground distance left to the end of the route from (px, pz), following the line. */
    public double remaining(double px, double pz) {
        return Math.max(0, length - projectionAlong(px, pz));
    }

    /**
     * The highest ground on the route within {@code distance} blocks of travel ahead: the route's own points already
     * carry the map's heights there, so a hill on a drawn path is known long before the nose reaches it.
     */
    public double highestAhead(double distance) {
        var nodes = route.nodes();
        if (nodes.size() < 2) return Double.NEGATIVE_INFINITY;
        int start = Math.min(segment, nodes.size() - 2);
        double highest = nodes.get(start).y();
        double left = distance;
        for (int i = start + 1; i < nodes.size(); i++) {
            Route.Node a = nodes.get(i - 1), b = nodes.get(i);
            left -= a.horizontalDistance(b);
            if (left < 0) break;
            highest = Math.max(highest, b.y());
        }
        return highest;
    }

    /** How much of the route is behind the player, 0..1. */
    public double progress(double px, double pz) {
        return length <= 0 ? 1 : Math.max(0, Math.min(1, projectionAlong(px, pz) / length));
    }

    /**
     * Whether the end has been reached: at the last node, with the line behind the player. The progress check keeps a
     * route that loops back near its own end from finishing on the way past it.
     */
    public boolean finished(double px, double pz, double arriveRadius) {
        if (route.isEmpty()) return true;
        if (route.size() == 1) return Math.hypot(route.first().x() - px, route.first().z() - pz) <= arriveRadius;
        Route.Node last = route.last();
        return Math.hypot(last.x() - px, last.z() - pz) <= arriveRadius
                && projectionAlong(px, pz) >= length - Math.max(1, arriveRadius);
    }

    private static double clamp(double t) {
        return t < 0 ? 0 : t > 1 ? 1 : t;
    }
}
