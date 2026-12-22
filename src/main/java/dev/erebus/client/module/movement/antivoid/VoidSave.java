package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.movement.BridgeMath;
import dev.erebus.client.module.movement.ClutchMath;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Landing;
import java.util.List;
import java.util.function.IntFunction;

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

    /**
     * Other ground for a later throw is looked for this many ticks before the ground known runs out, so that a search
     * that takes some ticks is done in time.
     */
    private static final int LOOK_AHEAD = 3;

    private static final int WARM_UPS = 300;

    private VoidPearlPlanner search;
    private int searchAge;
    private Landing target;
    /** Ground that stays in reach longer than the target, and the search for it. */
    private Landing later;
    private VoidPearlPlanner laterSearch;

    /** Time spent searching since it was last asked for. */
    private long searched;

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
        if (found == null && later != null) found = now.again(later, 0); // the wait was for this one
        if (found == null && search != now && search.best() != null) {
            // it took more than a tick, and what it found is out of reach by now: look again from here
            begin(now);
            found = look(now, budgetNanos);
        }
        if (found != null && (held == null || found.odds() > held.odds())) held = found;
        return target = held;
    }

    /** Nanoseconds spent on searches since the last call: what they cost a tick. */
    public long takeNanos() {
        long out = searched;
        searched = 0;
        return out;
    }

    private void run(VoidPearlPlanner search, long budgetNanos) {
        long start = System.nanoTime();
        search.step(budgetNanos);
        searched += System.nanoTime() - start;
    }

    private void begin(VoidPearlPlanner now) {
        search = now;
        searchAge = 0;
    }

    /** Goes on with the search, and gives what it has found as a throw from here, if it is ready and still reaches. */
    private Landing look(VoidPearlPlanner now, long budgetNanos) {
        run(search, budgetNanos);
        Landing best = search.best();
        if (best == null || !best.sure() && !search.finished()) return null;
        return search == now ? best : now.again(best, 0);
    }

    /**
     * Whether waiting is safe: a throw begun {@code margin} ticks from now would still land you, on whatever ground,
     * with odds no worse than the one planned now. Of the grounds known the soonest is often the first to get out of
     * reach (the edge you just left), so another that lasts longer is looked for before that. A search that isn't done
     * in time counts as no.
     *
     * @param from the planner for a throw that begins this many ticks from now
     */
    public boolean landsLater(IntFunction<VoidPearlPlanner> from, int margin, long budgetNanos) {
        if (target == null) return false;
        int odds = target.odds();
        VoidPearlPlanner soon = from.apply(margin);
        if (inReach(soon, target, margin, odds) || inReach(soon, later, margin, odds)) {
            int ahead = margin + LOOK_AHEAD;
            VoidPearlPlanner then = from.apply(ahead);
            if (inReach(then, target, ahead, odds) || inReach(then, later, ahead, odds)) {
                laterSearch = null;
            } else {
                lookLater(then, ahead, odds, budgetNanos);
            }
            return true;
        }
        // the ground known is gone in a moment: is there any other that isn't?
        if (lookLater(soon, margin, odds, budgetNanos)) return true;
        // a search still under way gets the tick that is to spare, no more
        return !laterSearch.finished() && inReach(from.apply(margin - 1), target, margin - 1, odds);
    }

    /**
     * Whether a throw begun {@code delay} ticks from now would land you for sure, for a fall that needs none yet.
     *
     * @param from the planner for a throw that begins then
     */
    public boolean landsFrom(VoidPearlPlanner from, int delay, long budgetNanos) {
        return inReach(from, later, delay, VoidPearlPlanner.SAMPLES)
                || lookLater(from, delay, VoidPearlPlanner.SAMPLES, budgetNanos);
    }

    private static boolean inReach(VoidPearlPlanner from, Landing l, int delay, int odds) {
        if (l == null) return false;
        Landing then = from.again(l, delay);
        return then != null && then.odds() >= odds;
    }

    /** Goes on with the search for a throw {@code delay} ticks from now, and keeps what it finds if that will do. */
    private boolean lookLater(VoidPearlPlanner from, int delay, int odds, long budgetNanos) {
        long start = System.nanoTime();
        boolean begun = laterSearch == null || laterSearch.finished();
        if (begun) laterSearch = from;
        run(laterSearch, budgetNanos);
        if (!begun && laterSearch.finished() && !inReach(from, laterSearch.best(), delay, odds)) {
            laterSearch = from; // begun some ticks ago, and what it found is gone: look again from here
            run(laterSearch, budgetNanos - (System.nanoTime() - start));
        }
        if (!inReach(from, laterSearch.best(), delay, odds)) return false;
        later = laterSearch.best();
        return true;
    }

    /**
     * One tick of the turn. The click goes out on the first tick the view as it is does what the planned throw was
     * chosen for ({@link VoidPearlPlanner#asGood}), whether or not the camera has arrived. A planned throw that isn't
     * sure goes out once the camera has arrived. Any other landing the view happens to be on is only taken when none is
     * planned any more.
     */
    public Aim aim(VoidPearlPlanner now, float yaw, float pitch, long budgetNanos) {
        Landing next = plan(now, budgetNanos);
        Landing here = now.check(yaw, pitch);
        boolean click = here != null && (next == null || here.sure() && now.asGood(here, next)
                || off(next, yaw, pitch) <= (next.sure() ? ARRIVED : AIM_SLACK)
                // all but there and nearly as good, and a tick later it would be worse
                || next.turn() == 0 && here.odds() >= next.odds() - 1 && !inReach(now, next, 1, here.odds()));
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
            VoidFall.reaches(b, floor, -64, 200, 0.02);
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
        later = null;
        laterSearch = null;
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
