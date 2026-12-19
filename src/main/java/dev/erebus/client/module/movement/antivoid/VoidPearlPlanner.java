package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Searches pearl throws for the earliest landing on standable ground that comes before the void kills you.
 *
 * <p>Coarse pass first: every 6 degrees of yaw and every 3 degrees of pitch from 30 below the horizon to 80 above,
 * each throw flown with {@link PearlPhysics} from your eye with your motion added. Then a fine pass (1 degree of yaw
 * and half a degree of pitch) around the five best coarse landings. A throw lands when the pearl hits the top face of
 * a block {@link VoidFall.Ground} accepts and {@code leadTicks + flight < ticksToVoid}: the turn and the round trip
 * come first, and a landing after the void is no save. Among the landings the earliest wins; within 5 ticks of it
 * the one nearer your last safe ground and further from enemy players. The work is split by {@link #step(long)} so
 * a plan fits in a few milliseconds a tick.
 */
public final class VoidPearlPlanner {
    /** Pearl flight ticks considered when the setup gives no range. */
    public static final int DEFAULT_MAX_FLIGHT = 40;
    private static final int COARSE_YAW_STEP = 6;
    private static final int COARSE_PITCH_STEP = 3;
    private static final float MIN_PITCH = -30f;
    private static final float MAX_PITCH = 80f;
    private static final int FINE_KEEP = 5;
    private static final int FINE_YAW_HALF = 6;
    private static final float FINE_YAW_STEP = 1f;
    private static final float FINE_PITCH_HALF = 2f;
    private static final float FINE_PITCH_STEP = 0.5f;
    private static final int TIE_TICKS = 5;
    private static final double ENEMY_RANGE = 6;
    private static final double ENEMY_WEIGHT = 8;
    private static final double TOP_SLACK = 0.05;

    /** A landing throw: the view to throw with, where the pearl lands (a point on the block top), its flight ticks. */
    public record Landing(float yaw, float pitch, double x, double y, double z, int ticks) {
    }

    /**
     * What a plan is made from: your eye position and motion per tick (the pearl starts at this x and z at eye height
     * minus 0.1 and takes your motion on, y too as you are airborne), the forecast fall (ticks until the void kills
     * and its path; the planner reads only the eye and motion), the lead the turn and the round trip need in ticks,
     * where you last stood on safe ground, the feet of the players who are not your teammates, and the longest pearl
     * flight to consider in ticks.
     */
    public record Setup(double eyeX, double eyeY, double eyeZ, double vx, double vy, double vz, int ticksToVoid,
                        double[] fallPath, int leadTicks, double homeX, double homeZ, List<double[]> enemies,
                        int maxFlight) {
        /** A setup with the default pearl range ({@value #DEFAULT_MAX_FLIGHT} ticks of flight). */
        public Setup(double eyeX, double eyeY, double eyeZ, double vx, double vy, double vz, int ticksToVoid,
                     double[] fallPath, int leadTicks, double homeX, double homeZ, List<double[]> enemies) {
            this(eyeX, eyeY, eyeZ, vx, vy, vz, ticksToVoid, fallPath, leadTicks, homeX, homeZ, enemies,
                    DEFAULT_MAX_FLIGHT);
        }
    }

    private final Setup s;
    private final PearlPhysics.World world;
    private final VoidFall.Ground ground;
    /** Flight ticks a throw is flown for: the pearl range and the ticks the fall has left. */
    private final int limit;
    private final List<Landing> coarse = new ArrayList<>();
    private final List<Landing> fine = new ArrayList<>();
    private final List<Landing> found = new ArrayList<>();
    private int next;
    private int fineNext;
    private boolean coarseDone;
    private boolean done;

    public VoidPearlPlanner(Setup s, PearlPhysics.World world, VoidFall.Ground ground) {
        this.s = s;
        this.world = world;
        this.ground = ground;
        this.limit = Math.max(1, Math.min(s.maxFlight(), Math.max(1, s.ticksToVoid())));
    }

    /** Runs the search for about {@code budgetNanos} (at least one throw per call); true when it is finished. */
    public boolean step(long budgetNanos) {
        if (done) return true;
        long start = System.nanoTime();
        if (!coarseDone) {
            int pitches = Math.round((MAX_PITCH - MIN_PITCH) / COARSE_PITCH_STEP) + 1;
            int total = (360 / COARSE_YAW_STEP) * pitches;
            while (next < total) {
                float yaw = (next / pitches) * COARSE_YAW_STEP;
                float pitch = MIN_PITCH + (next % pitches) * COARSE_PITCH_STEP;
                next++;
                Landing l = throwTo(yaw, pitch);
                if (l != null) {
                    coarse.add(l);
                    found.add(l);
                }
                if (System.nanoTime() - start >= budgetNanos) return false;
            }
            coarseDone = true;
            buildFine();
        }
        while (fineNext < fine.size()) {
            Landing c = fine.get(fineNext++);
            Landing l = throwTo(c.yaw(), c.pitch());
            if (l != null) found.add(l);
            if (System.nanoTime() - start >= budgetNanos) return false;
        }
        done = true;
        return true;
    }

    /** Whether the search has finished (then {@link #best()} will not change any more). */
    public boolean finished() {
        return done;
    }

    /** The throw to make now, or null when no throw saves you: the earliest landing, near-ties by side score. */
    public Landing best() {
        int earliest = Integer.MAX_VALUE;
        for (Landing l : found) earliest = Math.min(earliest, s.leadTicks() + l.ticks());
        Landing best = null;
        double bestScore = 0;
        for (Landing l : found) {
            int time = s.leadTicks() + l.ticks();
            if (time > earliest + TIE_TICKS) continue;
            double score = score(l);
            if (best == null || score > bestScore || (score == bestScore && time < s.leadTicks() + best.ticks())) {
                best = l;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * One throw along this exact view with this setup's motion: the landing it makes, or null. Used at the click
     * tick, when the view and the motion are what the server gets: give the setup the ticks the fall has left and a
     * lead of zero, and the time rule reads "lands before the void".
     */
    public static Landing check(Setup s, PearlPhysics.World world, VoidFall.Ground ground, float yaw, float pitch) {
        return new VoidPearlPlanner(s, world, ground).throwTo(yaw, pitch);
    }

    private void buildFine() {
        List<Landing> ranked = new ArrayList<>(coarse);
        ranked.sort(Comparator.comparingInt((Landing l) -> s.leadTicks() + l.ticks())
                .thenComparing(Comparator.comparingDouble(this::score).reversed()));
        List<Landing> kept = new ArrayList<>();
        for (Landing l : ranked) {
            boolean same = false;
            for (Landing k : kept) same |= k.x() == l.x() && k.z() == l.z();
            if (same) continue;
            kept.add(l);
            if (kept.size() == FINE_KEEP) break;
        }
        for (Landing k : kept) {
            for (int dy = -FINE_YAW_HALF; dy <= FINE_YAW_HALF; dy++) {
                for (float dp = -FINE_PITCH_HALF; dp <= FINE_PITCH_HALF + 1e-4f; dp += FINE_PITCH_STEP) {
                    float pitch = k.pitch() + dp;
                    if (pitch < MIN_PITCH || pitch > MAX_PITCH) continue;
                    fine.add(new Landing(k.yaw() + dy * FINE_YAW_STEP, pitch, 0, 0, 0, 0));
                }
            }
        }
    }

    private Landing throwTo(float yaw, float pitch) {
        double[] v = PearlPhysics.launch(yaw, pitch, 0, 0, s.vx(), s.vy(), s.vz(), false);
        PearlPhysics.Flight f = PearlPhysics.fly(s.eyeX(), s.eyeY() - PearlPhysics.EYE_DROP, s.eyeZ(), v, limit, world,
                true);
        if (!f.landed()) return null;
        double[] p = f.path();
        double ix = p[p.length - 3], iy = p[p.length - 2], iz = p[p.length - 1];
        double top = Math.rint(iy);
        if (Math.abs(iy - top) > TOP_SLACK) return null; // came in from the side or below: nothing to stand on there
        if (!ground.standable((int) Math.floor(ix), (int) top - 1, (int) Math.floor(iz))) return null;
        if (s.leadTicks() + f.ticks() >= s.ticksToVoid()) return null; // lands after you are already gone
        return new Landing(yaw, pitch, ix, top, iz, f.ticks());
    }

    /** Side score: closer to home is better, and every enemy within 6 blocks of the landing costs 8 blocks of home. */
    private double score(Landing l) {
        double home = Math.hypot(l.x() - s.homeX(), l.z() - s.homeZ());
        int near = 0;
        for (double[] e : s.enemies()) {
            if (e == null || e.length < 3) continue;
            double dx = l.x() - e[0], dy = l.y() - e[1], dz = l.z() - e[2];
            if (dx * dx + dy * dy + dz * dz <= ENEMY_RANGE * ENEMY_RANGE) near++;
        }
        return -home - ENEMY_WEIGHT * near;
    }
}
