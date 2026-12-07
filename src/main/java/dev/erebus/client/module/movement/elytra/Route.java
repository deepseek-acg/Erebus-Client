package dev.erebus.client.module.movement.elytra;

import java.util.ArrayList;
import java.util.List;

/**
 * An ordered list of points to fly through, in world coordinates. A node's y is the ground height the plan recorded
 * there (the map's surface); the flyer adds its own clearance on top, so a route never means "fly through the floor".
 *
 * <p>Immutable: the editing methods return a new route.
 */
public final class Route {
    /** How many points one very long segment may be broken into, so a tiny spacing can't allocate without bound. */
    private static final int MAX_STEPS_PER_SEGMENT = 10_000;
    /** A hard ceiling on a resampled route, for the same reason. */
    private static final int MAX_NODES = 50_000;

    /** One point along a route. */
    public record Node(double x, double y, double z) {
        /** Distance between two nodes over the ground, ignoring height. */
        public double horizontalDistance(Node other) {
            return Math.hypot(other.x - x, other.z - z);
        }

        /** A point {@code t} (0..1) of the way from this node to {@code other}, height included. */
        public Node lerp(Node other, double t) {
            return new Node(x + (other.x - x) * t, y + (other.y - y) * t, z + (other.z - z) * t);
        }
    }

    private final List<Node> nodes;

    public Route(List<Node> nodes) {
        this.nodes = List.copyOf(nodes);
    }

    public static Route of(Node... nodes) {
        return new Route(List.of(nodes));
    }

    public static Route empty() {
        return new Route(List.of());
    }

    public List<Node> nodes() {
        return nodes;
    }

    public boolean isEmpty() {
        return nodes.isEmpty();
    }

    public int size() {
        return nodes.size();
    }

    public Node first() {
        return nodes.getFirst();
    }

    public Node last() {
        return nodes.getLast();
    }

    /** Length of the route over the ground (height is left out, as elytra covers it anyway). */
    public double length() {
        double total = 0;
        for (int i = 1; i < nodes.size(); i++) total += nodes.get(i - 1).horizontalDistance(nodes.get(i));
        return total;
    }

    /**
     * A copy with extra points added so no two neighbours are further apart than {@code maxSpacing} (over the
     * ground). The original corners stay exactly where they were, so a resampled route is the same shape: each
     * segment is cut into equal steps, and its end point is kept exactly rather than rounded to the last step.
     *
     * <p>A spacing of zero, a negative one, NaN or infinity leaves the route as it is. Absurdly small spacings over
     * long segments are capped ({@link #MAX_STEPS_PER_SEGMENT}, {@link #MAX_NODES}), so a mistyped setting can't
     * build a route of millions of points; the rest of the route is then kept as its original corners.
     */
    public Route resampled(double maxSpacing) {
        if (nodes.size() < 2 || !(maxSpacing > 0) || Double.isInfinite(maxSpacing)) return this;
        List<Node> out = new ArrayList<>();
        out.add(nodes.getFirst());
        for (int i = 1; i < nodes.size(); i++) {
            Node a = nodes.get(i - 1), b = nodes.get(i);
            if (out.size() >= MAX_NODES) { // out of room: keep the corners rather than crowd them
                out.add(b);
                continue;
            }
            double d = a.horizontalDistance(b);
            if (d <= 1e-9) { // a repeated point: keep it exactly, there is nothing to cut
                out.add(b);
                continue;
            }
            int steps = (int) Math.max(1, Math.min(MAX_STEPS_PER_SEGMENT, Math.ceil(d / maxSpacing)));
            for (int s = 1; s < steps; s++) out.add(a.lerp(b, (double) s / steps));
            out.add(b); // exact: lerping to 1 can round the last coordinate
        }
        return new Route(out);
    }

}
