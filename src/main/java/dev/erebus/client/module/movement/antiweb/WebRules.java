package dev.erebus.client.module.movement.antiweb;

import dev.erebus.client.module.movement.antiweb.WaterFlow.Cell;
import java.util.Collection;
import java.util.Map;

/** How good a way out of a cobweb is, for Anti Web, with no game state in it. */
public final class WebRules {
    /** A landing nearer than this may still be in the web, or in reach of the same hits. */
    public static final double MIN_AWAY = 3;
    /** Beyond this an enemy is far enough away, and the pearl may as well land sooner. */
    private static final double SAFE_FROM = 12;
    /** Degrees the camera turns in a tick, about: what a turn costs next to the ticks of a way out. */
    private static final double TURN_PER_TICK = 40;
    /** What a web the water leaves standing counts for, in ticks: more than any that it takes away can take. */
    private static final double LEFT_STANDING = 1000;

    private WebRules() {
    }

    /**
     * The ticks until water from a place has broken the webs you are in, plus the turn it takes, with every web it
     * doesn't get to counted dearly. {@link Double#MAX_VALUE} when it breaks none of them.
     *
     * @param reached the blocks the water gets to ({@link WaterFlow#reach})
     */
    public static double waterCost(Collection<Cell> webs, Map<Cell, Integer> reached, double turn) {
        int last = 0, left = 0;
        for (Cell c : webs) {
            Integer at = reached.get(c);
            if (at == null) left++;
            else last = Math.max(last, at);
        }
        return left == webs.size() ? Double.MAX_VALUE : left * LEFT_STANDING + last + turn / TURN_PER_TICK;
    }

    /**
     * What a pearl's landing is worth: far from the nearest enemy, there soon and with little turning.
     *
     * @param enemy blocks from the landing to the nearest enemy, a large number for nobody around
     * @param away  blocks from where you are to the landing
     */
    public static double pearlWorth(double enemy, double away, int flight, double turn) {
        if (away < MIN_AWAY) return Double.NEGATIVE_INFINITY;
        return Math.min(enemy, SAFE_FROM) - 0.4 * (flight + turn / TURN_PER_TICK);
    }

    /** Whether breaking the web by hand, as you are doing, gets you out as soon as water would. */
    public static boolean leaveToHand(int breakTicks, double done, int waterTicks) {
        return breakTicks != Integer.MAX_VALUE && breakTicks * (1 - done) <= waterTicks;
    }
}
