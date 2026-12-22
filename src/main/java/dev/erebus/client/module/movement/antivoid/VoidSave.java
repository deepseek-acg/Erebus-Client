package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.movement.BridgeMath;
import dev.erebus.client.module.movement.ClutchMath;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Landing;
import java.util.List;

/**
 * The throw of one fall, kept from tick to tick. Each tick hands in a planner made from where you are now; the ground
 * once chosen is aimed at again from there, so neither the turn nor the drop meanwhile makes the throw stale. Ground is
 * searched for only while none is chosen or the chosen one is out of reach, and a search under way goes on until your
 * motion leaves the fall it was made for: a hit, not gravity or drag.
 */
public final class VoidSave {
    /** How far (blocks) and by how much a tick you may be off the fall a search was made for. */
    private static final double PLACE_SLACK = 0.35, SPEED_SLACK = 0.1;
    /** How close to the aim the view has to be for a click that isn't sure: when the aim itself is sure, or isn't. */
    private static final double ARRIVED = 0.3, AIM_SLACK = 1;

    private static final int WARM_UPS = 300;

    private VoidPearlPlanner search;
    private int searchAge;
    private Landing target;

    /** What to do with the camera this tick: the throw to aim at (null for none), and whether to click right now. */
    public record Aim(Landing at, boolean click) {
    }

    /**
     * The throw to make from here, or null while none is known. Runs the search for up to {@code budgetNanos} when it
     * has to look for one. A landing that isn't sure is only given once the search has nothing better.
     */
    public Landing plan(VoidPearlPlanner now, long budgetNanos) {
        searchAge++;
        Landing held = target == null ? null : now.again(target, 0);
        if (held != null && held.sure()) return target = held;
        if (search == null || search.finished() || strayed(now)) begin(now);
        Landing found = look(now, budgetNanos);
        if (found == null && search != now && search.best() != null) {
            // it took more than a tick, and what it found is out of reach by now: look again from here
            begin(now);
            found = look(now, budgetNanos);
        }
        if (found != null && (held == null || found.odds() > held.odds())) held = found;
        return target = held;
    }

    private void begin(VoidPearlPlanner now) {
        search = now;
        searchAge = 0;
    }

    /** Goes on with the search, and gives what it has found as a throw from here, if it is ready and still reaches. */
    private Landing look(VoidPearlPlanner now, long budgetNanos) {
        search.step(budgetNanos);
        Landing best = search.best();
        if (best == null || !best.sure() && !search.finished()) return null;
        return search == now ? best : now.again(best, 0);
    }

    /**
     * One tick of the turn. The click goes out on the first tick the view as it is lands you for sure, whether or not
     * the camera has arrived; with no sure landing to be had, once it has arrived or when nothing better can come.
     */
    public Aim aim(VoidPearlPlanner now, float yaw, float pitch, long budgetNanos) {
        Landing next = plan(now, budgetNanos);
        Landing here = now.check(yaw, pitch);
        boolean click = here != null && (here.sure() || next == null
                || off(next, yaw, pitch) <= (next.sure() ? ARRIVED : AIM_SLACK));
        return new Aim(next, click);
    }

    /**
     * Runs a few searches in a made-up world, for the Java compiler: code that has never run is many times slower, and
     * the first fall of a session could be over before its search was. Touches nothing of the game, so any thread will
     * do.
     */
    public static void warmUp() {
        PearlPhysics.World air = new PearlPhysics.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                return fy >= 0 && ty < 0 && Math.abs(tx) < 20 ? fy / (fy - ty) : -1;
            }

            @Override
            public boolean water(double x, double y, double z) {
                return false;
            }
        };
        ClutchMath.Floor floor = (minX, minZ, maxX, maxZ, fromY, toY) ->
                fromY >= 0 && minX < 20 && maxX > -20 ? 0 : Double.NEGATIVE_INFINITY;
        for (int i = 0; i < WARM_UPS; i++) {
            BridgeMath.Body b = new BridgeMath.Body(21 + i % 9, 1, 0, 0.3, 0.3, 0, 0.08, 0.3, BridgeMath.HEIGHT, 1.62,
                    0, false, BridgeMath.GROUND_DRAG, 0, 0);
            VoidFall.Result fall = VoidFall.forecast(b, floor, -64, 200);
            VoidFall.steersBack(b, floor, -64, 200, 0.02);
            if (fall == null) continue;
            VoidPearlPlanner.Setup s = new VoidPearlPlanner.Setup(fall.path(), new double[]{b.x() - 0.3, 0.7, 0}, 1.62,
                    0.08, fall.ticksToVoid(), 19, 0, List.of(), VoidPearlPlanner.DEFAULT_MAX_FLIGHT);
            int turn = i % 5;
            VoidPearlPlanner p = new VoidPearlPlanner(s, (yaw, pitch) -> turn, air,
                    (x, y, z) -> y == -1 && Math.abs(x) < 20 && Math.abs(z) < 20, floor, -64);
            new VoidSave().aim(p, i, 0, Long.MAX_VALUE);
        }
    }

    /** Whether the last search looked everywhere and found nothing. */
    public boolean hopeless() {
        return target == null && search != null && search.finished() && search.best() == null;
    }

    /** Whether a throw is known or being looked for. */
    public boolean busy() {
        return target != null || search != null;
    }

    public void clear() {
        search = null;
        target = null;
        searchAge = 0;
    }

    /** Degrees between a view and the throw's. */
    public static double off(Landing l, float yaw, float pitch) {
        double turn = Math.abs(l.yaw() - yaw) % 360;
        return Math.hypot(Math.min(turn, 360 - turn), l.pitch() - pitch);
    }

    /** Whether you are no longer on the fall the search was made for. */
    private boolean strayed(VoidPearlPlanner now) {
        double[][] path = search.setup().path();
        if (searchAge + 1 >= path.length) return true;
        double[][] real = now.setup().path();
        return apart(path[searchAge], real[0]) > PLACE_SLACK
                || apart(sub(path[searchAge + 1], path[searchAge]), sub(real[1], real[0])) > SPEED_SLACK;
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double apart(double[] a, double[] b) {
        double[] d = sub(a, b);
        return Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
    }
}
