package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.movement.BridgeMath;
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
     * has to look for one, or for more room on the ground it has. A throw that may miss, or whose view is on a block,
     * is only given once the search has nothing better.
     */
    public Landing plan(VoidPearlPlanner now, long budgetNanos) {
        long start = System.nanoTime();
        searchAge++;
        Landing held = target == null ? null : now.again(target, 0);
        if (held != null && held.good()) return target = roomier(now, held, budgetNanos);
        if (search == null || search.finished() || strayed(now)) begin(now);
        Landing found = look(now, budgetNanos);
        if (found == null && later != null) found = now.again(later, 0); // the wait was for this one
        if (found == null && search != now && search.best() != null) {
            // it took more than a tick, and what it found is out of reach by now: look again from here
            begin(now);
            found = look(now, budgetNanos - (System.nanoTime() - start));
        }
        if (found != null && (held == null || found.worth() > held.worth())) held = found;
        return target = held;
    }

    /** The throw known, or one with more room to the same ground, if a search that is still under way finds it. */
    private Landing roomier(VoidPearlPlanner now, Landing held, long budgetNanos) {
        if (held.roomy() || search == null || search.finished() || strayed(now)) return held;
        run(search, budgetNanos);
        Landing found = search.best() == null ? null : now.again(search.best(), 0);
        return found != null && found.good() && found.room() > held.room() && now.deeper(found, held) ? found : held;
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

    /**
     * Goes on with the search, and gives what it has found as a throw from here, if that still reaches. One that may
     * miss, or whose view is on a block, waits for the search to finish, but not until it is out of reach.
     */
    private Landing look(VoidPearlPlanner now, long budgetNanos) {
        run(search, budgetNanos);
        Landing best = search.best();
        if (best == null) return null;
        Landing from = search == now ? best : now.again(best, 0);
        if (from == null || best.good() || search.finished()) return from;
        return inReach(now, best, 1, from.worth()) ? null : from;
    }

    /**
     * Whether waiting is safe: a throw begun {@code margin} ticks from now would still land you, on whatever ground,
     * and be {@code worth} as much. Of the grounds known the soonest is often the first to get out of reach (the edge
     * you just left), so another that lasts longer is looked for before that. While that search isn't done nobody
     * knows whether there is any: the wait goes on for the tick that is to spare, and then the throw that is known
     * goes out.
     *
     * @param from the planner for a throw that begins this many ticks from now
     */
    public boolean landsLater(IntFunction<VoidPearlPlanner> from, int margin, int worth, long budgetNanos) {
        if (target == null) return false;
        VoidPearlPlanner soon = from.apply(margin);
        if (inReach(soon, target, margin, worth) || inReach(soon, later, margin, worth)) {
            int ahead = margin + LOOK_AHEAD;
            VoidPearlPlanner then = from.apply(ahead);
            if (inReach(then, target, ahead, worth) || inReach(then, later, ahead, worth)) {
                laterSearch = null;
            } else {
                lookLater(then, ahead, worth, budgetNanos);
            }
            return true;
        }
        // the ground known is gone in a moment: is there any other that isn't?
        if (lookLater(soon, margin, worth, budgetNanos)) return true;
        // a search still under way gets the tick that is to spare, no more
        return !laterSearch.finished() && inReach(from.apply(margin - 1), target, margin - 1, worth);
    }

    private static boolean inReach(VoidPearlPlanner from, Landing l, int delay, int worth) {
        return l != null && from.reaches(l, delay, worth);
    }

    /** Goes on with the search for a throw {@code delay} ticks from now, and keeps what it finds if that will do. */
    private boolean lookLater(VoidPearlPlanner from, int delay, int worth, long budgetNanos) {
        long start = System.nanoTime();
        boolean begun = laterSearch == null || laterSearch.finished();
        if (begun) laterSearch = from;
        run(laterSearch, budgetNanos);
        if (!begun && laterSearch.finished() && !inReach(from, laterSearch.best(), delay, worth)) {
            laterSearch = from; // begun some ticks ago, and what it found is gone: look again from here
            run(laterSearch, budgetNanos - (System.nanoTime() - start));
        }
        if (!inReach(from, laterSearch.best(), delay, worth)) return false;
        later = laterSearch.best();
        return true;
    }

    /**
     * One tick of the turn. The click goes out on the first tick the view as it is does what the planned throw was
     * chosen for ({@link VoidPearlPlanner#asGood}), whether or not the camera has arrived. A planned throw that isn't
     * sure goes out once the camera has arrived. Any other landing the view happens to be on is only taken when none is
     * planned any more: once the search has looked everywhere, or on the last tick that view lands you.
     */
    public Aim aim(VoidPearlPlanner now, float yaw, float pitch, long budgetNanos) {
        Landing next = plan(now, budgetNanos);
        // each tick of the fall moves the spot with the most room a little
        if (next != null && next.good()) next = target = now.roomier(next);
        Landing here = now.check(yaw, pitch);
        return new Aim(next, here != null && clicks(now, here, next, yaw, pitch));
    }

    /** Whether to click with the view that lands you {@code here}, while {@code next} is planned (null for nothing). */
    private boolean clicks(VoidPearlPlanner now, Landing here, Landing next, float yaw, float pitch) {
        if (next == null) return hopeless() || !inReach(now, here, 1, here.worth());
        // a view that may miss is taken only if the planned throw would not do better a tick later
        if (now.asGood(here, next) && (here.good() || !inReach(now, next, 1, here.worth()))) return true;
        if (off(next, yaw, pitch) <= (next.sure() ? ARRIVED : AIM_SLACK)) {
            // a hair off a throw that only just lands, or there a tick early: wait while the throw is as good later
            return here.worth() >= next.worth() || next.turn() == 0 && !inReach(now, next, 1, next.worth());
        }
        // all but there and nearly as good, and a tick later it would be worse
        return next.turn() == 0 && here.worth() >= next.worth() - 1 && !inReach(now, next, 1, here.worth());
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
        VoidFall.Terrain floor = new Footing(new Footing.Blocks() {
            @Override
            public double topAt(int x, int y, int z, double minX, double minZ, double maxX, double maxZ,
                                double fromY) {
                return y < 0 && Math.abs(x) < 20 && y + 1 <= fromY ? y + 1 : Double.NEGATIVE_INFINITY;
            }

            @Override
            public boolean covers(int x, int y, int z, double minX, double minZ, double maxX, double maxZ,
                                  double from, double to) {
                return y < 0 && Math.abs(x) < 20;
            }

            @Override
            public double slide(int x, int y, int z, int axis, double[] box, double by) {
                return by;
            }
        });
        for (int i = 0; i < WARM_UPS; i++) {
            BridgeMath.Body b = new BridgeMath.Body(21 + i % 9, 1, 0, 0.3, 0.3, 0, 0.08, 0.3, BridgeMath.HEIGHT, 1.62,
                    0, false, BridgeMath.GROUND_DRAG, 0, 0);
            VoidFall.Result fall = VoidFall.forecast(b, floor, -64, 200);
            VoidFall.reaches(b, floor, -64, 200, 0.02);
            if (fall == null) continue;
            VoidPearlPlanner.Setup s = new VoidPearlPlanner.Setup(fall.path(), new double[]{b.x() - 0.3, 0.7, 0}, 1.62,
                    0.08, fall.ticks(), 19, 0, List.of(), VoidPearlPlanner.DEFAULT_MAX_FLIGHT);
            int turn = i % 5;
            VoidPearlPlanner p = new VoidPearlPlanner(s, (yaw, pitch) -> turn,
                    (x, y, z, yaw, pitch) -> VoidPearlPlanner.Sight.CLEAR, air,
                    (x, y, z) -> y == -1 && Math.abs(x) < 20 && Math.abs(z) < 20, floor, -64);
            new VoidSave().aim(p, i, 0, Long.MAX_VALUE);
        }
    }

    /** Whether the last search looked everywhere and found nothing. */
    public boolean hopeless() {
        return target == null && search != null && search.finished() && search.best() == null;
    }

    /** Whether the search for a throw has ground left to look at. */
    public boolean searching() {
        return search != null && !search.finished();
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
