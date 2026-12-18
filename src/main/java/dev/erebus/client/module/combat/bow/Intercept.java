package dev.erebus.client.module.combat.bow;

import dev.erebus.client.module.combat.bow.ArrowFlight.Shot;
import dev.erebus.client.module.combat.bow.Futures.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Picks the aim that hits the most predicted futures. Candidates are the middle and the lower third of each path's
 * body (each found by fixed point on the arrival tick, since the flight time depends on where we aim) plus the
 * weight-averaged middle of all paths; a path counts as hit when the simulated arrow's move segments cross its
 * hitbox, inflated by 0.3 as the game does for arrows.
 *
 * <p>Candidates are ranked by their expected hit chance under the game's arrow spread, which is the real aim error:
 * the shot is perturbed over a fixed grid of angular offsets and each path's weight is scaled by the share of those
 * shots that hit it. Because the spread is angular it grows with range, and averaging over it pulls the aim towards
 * the likely bodies by itself, so an aim on a box edge that also grazes an unlikely future loses to one centred on
 * the likely body. Ties go to the larger nominal weight (what {@link Result#chance} reports, the weight the
 * unperturbed shot hits), then to the spot nearest the likeliest body.
 * Candidates behind a block are skipped, so a future the arrow cannot reach never decides the aim.
 */
public final class Intercept {
    private static final double INFLATE = 0.3;
    /**
     * Spread of a bow shot: the game adds triangle(0, 0.0172275 * inaccuracy) to each axis of the unit shot direction,
     * with inaccuracy 1 for a bow, so this is also the angular spread in radians.
     */
    private static final double SPREAD = 0.0172275;
    /**
     * Live vertical scatter over vanilla's. Measured at the crossing, the horizontal SD was 0.118 at 15 blocks and
     * 0.177 at 25 (vanilla 0.105 / 0.176), but the vertical SD was 0.165 and 0.299, about 1.6 times vanilla; pitch
     * mouse-step quantisation, release timing and the spawn packet's low-precision velocity add to it.
     */
    private static final double VERTICAL_SCATTER = 1.6;
    /** Grid points per axis; nine midpoint quantiles reach far enough into the tails to see over-the-head misses. */
    private static final int GRID = 9;
    /**
     * Sideways offsets (radians) at the midpoint quantiles (i + 0.5) / GRID of the spread triangle; a fixed grid keeps
     * the ranking deterministic, unlike sampling.
     */
    private static final double[] YAW_OFFSETS = quantiles(SPREAD, GRID);
    /** Pitch offsets (radians): the same quantiles widened by the measured vertical scatter. */
    private static final double[] PITCH_OFFSETS = quantiles(SPREAD * VERTICAL_SCATTER, GRID);
    private static final double WIDTH = 0.6, STAND = 1.8, SNEAK = 1.5;
    private static final int ROUNDS = 3;
    /** Segments are checked a little past the flight time because the shot time is fractional and approximate. */
    private static final int EXTRA_SEGMENTS = 2;
    private static final double EPS = 1e-9;

    /** True when a block stops the arrow between the two absolute points. */
    public interface Blocked {
        boolean between(double[] from, double[] to);
    }

    /** The chosen shot: look angles, aim point, flight ticks (without lead), chance to hit, likeliest path hit. */
    public record Result(double yaw, double pitch, double aimX, double aimY, double aimZ, double ticks,
                         double chance, Path best) {
    }

    private record Candidate(Shot shot, double[] point) {
    }

    private Intercept() {
    }

    /**
     * Solves for the arrow spawning at (ex, ey, ez); {@code leadTicks} (latency) is added to the flight time when
     * looking up where each path is on arrival. Null when no candidate is reachable.
     */
    public static Result solve(List<Path> paths, double ex, double ey, double ez, double speed, double sx,
                               double sy, double sz, int leadTicks, Blocked blocked) {
        if (paths.isEmpty()) return null;
        Path heaviest = paths.get(0);
        for (Path p : paths) if (p.weight() > heaviest.weight()) heaviest = p;

        List<Candidate> candidates = new ArrayList<>();
        double[] spawn = {ex, ey, ez};
        for (Path p : paths) {
            for (double fraction : new double[]{0.5, 1.0 / 3}) {
                Candidate c = fixedPoint(p, fraction, spawn, speed, sx, sy, sz, leadTicks, null);
                if (c != null) candidates.add(c);
            }
        }
        Candidate mean = fixedPoint(null, 0.5, spawn, speed, sx, sy, sz, leadTicks, paths);
        if (mean != null) candidates.add(mean);

        Result best = null;
        double bestDist = Double.MAX_VALUE, bestExpected = 0;
        for (Candidate c : candidates) {
            if (blocked.between(spawn, c.point())) continue;
            double score = 0, expected = 0;
            Path top = null;
            Shot[] spread = perturbed(c.shot());
            for (Path p : paths) {
                if (hits(p, c.shot(), speed, sx, sy, sz, spawn, leadTicks, INFLATE)) {
                    score += p.weight();
                    if (top == null || p.weight() > top.weight()) top = p;
                }
                int hit = 0;
                for (Shot s : spread) if (hits(p, s, speed, sx, sy, sz, spawn, leadTicks, INFLATE)) hit++;
                expected += p.weight() * hit / spread.length;
            }
            // On equal expected chances prefer the larger nominal weight, then the spot nearest the likeliest
            // path's body.
            double[] centre = centre(heaviest, leadTicks + (int) Math.round(c.shot().ticks()), 0.5);
            double dist = dist(centre, c.point());
            boolean better = best == null || expected > bestExpected + EPS
                    || (Math.abs(expected - bestExpected) <= EPS && score > best.chance() + EPS)
                    || (Math.abs(expected - bestExpected) <= EPS && Math.abs(score - best.chance()) <= EPS
                        && dist < bestDist);
            if (better) {
                best = new Result(c.shot().yaw(), c.shot().pitch(), c.point()[0], c.point()[1], c.point()[2],
                        c.shot().ticks(), score, top != null ? top : heaviest);
                bestDist = dist;
                bestExpected = expected;
            }
        }
        return best;
    }

    /**
     * The shot moved over the grid of spread offsets: pitch by u and yaw by v / cos(pitch), so that v is the sideways
     * angle whatever the pitch. Shot angles are in degrees, the offsets in radians.
     */
    private static Shot[] perturbed(Shot s) {
        double cos = Math.max(Math.cos(Math.toRadians(s.pitch())), EPS);
        Shot[] out = new Shot[PITCH_OFFSETS.length * YAW_OFFSETS.length];
        int n = 0;
        for (double u : PITCH_OFFSETS) {
            for (double v : YAW_OFFSETS) {
                out[n++] = new Shot(s.yaw() + Math.toDegrees(v / cos), s.pitch() + Math.toDegrees(u), s.ticks());
            }
        }
        return out;
    }

    /**
     * Inverse CDF of triangle(0, d), the difference of two uniform draws scaled by d, at the {@code n} midpoint
     * quantiles (i + 0.5) / n: F(x) = (x + d)^2 / (2d^2) below 0 and the mirror image above.
     */
    private static double[] quantiles(double d, int n) {
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double p = (i + 0.5) / n;
            out[i] = p <= 0.5 ? d * (Math.sqrt(2 * p) - 1) : d * (1 - Math.sqrt(2 * (1 - p)));
        }
        return out;
    }

    /**
     * Aim at a point of one path (or the weighted mean of {@code all} when given) at the tick the arrow arrives; that
     * tick depends on the aim, so it is iterated a few times. The returned shot is always for the returned point.
     */
    private static Candidate fixedPoint(Path p, double fraction, double[] spawn, double speed, double sx, double sy,
                                        double sz, int lead, List<Path> all) {
        int index = lead;
        double[] point = target(p, all, index, fraction);
        Shot shot = null;
        for (int round = 0; round < ROUNDS; round++) {
            shot = ArrowFlight.aim(point[0] - spawn[0], point[1] - spawn[1], point[2] - spawn[2], speed, sx, sy, sz);
            if (shot == null) return null;
            if (round == ROUNDS - 1) break;
            int next = lead + (int) Math.round(shot.ticks());
            if (next == index) break;
            index = next;
            point = target(p, all, index, fraction);
        }
        return new Candidate(shot, point);
    }

    private static double[] target(Path p, List<Path> all, int index, double fraction) {
        if (p != null) return centre(p, index, fraction);
        double[] sum = new double[3];
        for (Path q : all) {
            double[] c = centre(q, index, 0.5);
            for (int i = 0; i < 3; i++) sum[i] += c[i] * q.weight();
        }
        double total = 0;
        for (Path q : all) total += q.weight();
        for (int i = 0; i < 3; i++) sum[i] /= total;
        return sum;
    }

    private static double height(Path p) {
        return p.sneaking() ? SNEAK : STAND;
    }

    private static double[] centre(Path p, int index, double fraction) {
        int i = Math.min(Math.max(index, 0), p.x().length - 1);
        return new double[]{p.x()[i], p.y()[i] + height(p) * fraction, p.z()[i]};
    }

    private static double dist(double[] a, double[] b) {
        return Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2));
    }

    /** Whether any arrow move segment crosses the path's box, inflated by {@code inflate}, at that segment's tick. */
    private static boolean hits(Path p, Shot s, double speed, double sx, double sy, double sz, double[] spawn,
                                int lead, double inflate) {
        int last = (int) Math.ceil(s.ticks()) + EXTRA_SEGMENTS;
        double[] from = rel(s, speed, sx, sy, sz, 0);
        for (int k = 0; k <= last; k++) {
            double[] to = rel(s, speed, sx, sy, sz, k + 1);
            int i = Math.min(lead + k + 1, p.x().length - 1);
            double half = WIDTH / 2 + inflate;
            double[] lo = {p.x()[i] - half, p.y()[i] - inflate, p.z()[i] - half};
            double[] hi = {p.x()[i] + half, p.y()[i] + height(p) + inflate, p.z()[i] + half};
            if (crosses(spawn, from, to, lo, hi)) return true;
            from = to;
        }
        return false;
    }

    private static double[] rel(Shot s, double speed, double sx, double sy, double sz, double t) {
        return ArrowFlight.at(s.yaw(), s.pitch(), speed, sx, sy, sz, t);
    }

    /** Slab test of the segment (origin + a) to (origin + b) against the box. */
    private static boolean crosses(double[] origin, double[] a, double[] b, double[] lo, double[] hi) {
        double t0 = 0, t1 = 1;
        for (int axis = 0; axis < 3; axis++) {
            double start = origin[axis] + a[axis];
            double d = b[axis] - a[axis];
            if (Math.abs(d) < EPS) {
                if (start < lo[axis] || start > hi[axis]) return false;
                continue;
            }
            double near = (lo[axis] - start) / d, far = (hi[axis] - start) / d;
            if (near > far) {
                double tmp = near;
                near = far;
                far = tmp;
            }
            t0 = Math.max(t0, near);
            t1 = Math.min(t1, far);
            if (t0 > t1) return false;
        }
        return true;
    }
}
