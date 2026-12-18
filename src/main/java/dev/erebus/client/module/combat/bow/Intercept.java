package dev.erebus.client.module.combat.bow;

import dev.erebus.client.module.combat.bow.ArrowFlight.Shot;
import dev.erebus.client.module.combat.bow.Futures.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Picks the aim that hits the most predicted futures. Candidates are the middle and the lower third of each likely
 * path's body (each found by fixed point on the arrival tick, since the flight time depends on where we aim) plus the
 * weight-averaged middle of all paths; a path counts as hit when the simulated arrow's move segments cross its
 * hitbox, inflated by 0.3 as the game does for arrows.
 *
 * <p>Candidates are ranked by their expected hit chance under the arrow's scatter, which is the real aim error:
 * each path's weight is scaled by the chance the scattered shot still hits it. Sideways the shot is moved over fixed
 * quantiles of the spread; vertically, where the scatter is wider and most misses happen, the range of pitch
 * offsets that hits is found by bisection and the scatter's (normal) distribution is integrated over it exactly, so
 * the tail over a head still counts. Because the scatter is angular it grows with range, and averaging over it pulls
 * the aim towards the likely bodies by itself, so an aim on a box edge that also grazes an unlikely future loses to
 * one centred on the likely body. To keep this cheap without losing exactness, the search only tests the few arrow
 * segments around where the nominal shot crosses the path, and skips a path no pitch can reach sideways. Ties go
 * to the larger nominal weight (what {@link Result#chance} reports, the weight the unperturbed shot hits), then to
 * the spot nearest the likeliest body.
 * Candidates behind a block are skipped, so a future the arrow cannot reach never decides the aim.
 *
 * <p>The work grows with candidates times scored paths, so only paths that matter seed candidates
 * ({@link #SEED_WEIGHT}) or are scored ({@link #SCORE_WEIGHT}); an unlikely path still counts towards every candidate
 * that happens to hit it, as long as it is above the scoring floor.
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
    /**
     * SD (radians) of the pitch scatter: VERTICAL_SCATTER times the vanilla triangle's SD, d / sqrt(6). It is normal,
     * not a wider triangle, because the excess is a sum of independent errors (pitch steps, release timing, packet
     * precision), whose tail is bell-shaped; a bounded triangle made an aim just under a head look safe.
     */
    private static final double PITCH_SD = VERTICAL_SCATTER * SPREAD / Math.sqrt(6);
    /** Pitch searches stop at 4 SD; the scatter's probability beyond is under 1e-4. */
    private static final double PITCH_REACH = 4 * PITCH_SD;
    /**
     * Sideways offsets (radians) at the nine midpoint quantiles (i + 0.5) / 9 of the spread triangle; a fixed grid
     * keeps the ranking deterministic, unlike sampling.
     */
    private static final double[] YAW_OFFSETS = quantiles(SPREAD, 9);
    /** Pitch hit-interval ends are bisected to this (radians), about 2.5 mm at 25 blocks. */
    private static final double PITCH_TOLERANCE = 1e-4;
    /** Pitch offsets tried on each side when the unmoved pitch misses a path, to find the interval that hits it. */
    private static final int PITCH_SCAN = 8;
    private static final double WIDTH = 0.6, STAND = 1.8, SNEAK = 1.5;
    private static final int ROUNDS = 3;
    /** Segments are checked a little past the flight time because the shot time is fractional and approximate. */
    private static final int EXTRA_SEGMENTS = 2;
    /**
     * Segments either side of the nominal crossing that a scattered shot is tested on: scatter moves the crossing by
     * well under a tick, so the rest of the flight cannot hit and is skipped.
     */
    private static final int CROSSING_SLACK = 3;
    private static final double EPS = 1e-9;
    /**
     * Least weight of a path whose own middle and lower third become candidates. Aiming at a path this unlikely can
     * gain at most its weight over a candidate that misses it, and the weighted-mean candidate already leans towards
     * it; the heaviest path always seeds, so a solve never runs out of candidates.
     */
    static final double SEED_WEIGHT = 0.03;
    /**
     * Least weight of a path that is scored against the candidates. Each skipped path changes a candidate's score
     * by at most its weight, which only matters between candidates already that close; the heaviest path is always
     * scored, so a result always has a path to report.
     */
    static final double SCORE_WEIGHT = 0.005;
    /**
     * An aim within this of the previous aim counts as the same mode: the arrow's inflated half-width (0.3 + 0.3) plus
     * about a tick of walking, so the same mode a tick later is still near.
     */
    static final double HOLD_RADIUS = 0.8;
    /**
     * A jump away from the previous aim must buy at least this much expected hit chance: the camera cannot follow a
     * big jump within a tick or two, so one that may not finish before the release has to be worth a tenth of a hit.
     * It is capped at half the best chance (a jump that doubles the chance is taken), so a low-chance scene never
     * freezes on a stale point whose own chance is about 0.
     */
    static final double HOP_MARGIN = 0.10;

    /** True when a block stops the arrow between the two absolute points. */
    public interface Blocked {
        boolean between(double[] from, double[] to);
    }

    /**
     * The chosen shot: look angles, aim point, flight ticks (without lead), chance to hit, likeliest path hit, and
     * the expected chance under the arrow's scatter that candidates are ranked by.
     */
    public record Result(double yaw, double pitch, double aimX, double aimY, double aimZ, double ticks,
                         double chance, Path best, double expected) {
    }

    private record Candidate(Shot shot, double[] point) {
    }

    /** A candidate's result with the numbers it was ranked by. */
    private record Scored(Result result, double expected, double dist) {
        /**
         * On equal expected chances prefer the larger nominal weight, then the spot nearest the likeliest path's
         * body.
         */
        boolean beats(Scored o) {
            return o == null || expected > o.expected + EPS
                    || (Math.abs(expected - o.expected) <= EPS && result.chance() > o.result.chance() + EPS)
                    || (Math.abs(expected - o.expected) <= EPS && Math.abs(result.chance() - o.result.chance()) <= EPS
                        && dist < o.dist);
        }
    }

    /** Where and how the arrow leaves, and the latency added when looking up where a path is. */
    private record Launch(double[] spawn, double speed, double sx, double sy, double sz, int lead) {
    }

    private Intercept() {
    }

    /**
     * Solves for the arrow spawning at (ex, ey, ez); {@code leadTicks} (latency) is added to the flight time when
     * looking up where each path is on arrival. Null when no candidate is reachable.
     *
     * <p>{@code prevAim} (world x, y, z; null for none) is the aim chosen at the previous solve. It is added as a
     * candidate, and the best candidate within {@link #HOLD_RADIUS} of it wins over a better one farther away unless
     * that one is ahead by {@link #HOP_MARGIN} of expected chance or by half of its own, so the aim does not
     * flip between near-equal modes.
     */
    public static Result solve(List<Path> paths, double ex, double ey, double ez, double speed, double sx,
                               double sy, double sz, int leadTicks, Blocked blocked, double[] prevAim) {
        if (paths.isEmpty()) return null;
        Path heaviest = paths.get(0);
        for (Path p : paths) if (p.weight() > heaviest.weight()) heaviest = p;

        List<Candidate> candidates = new ArrayList<>();
        double[] spawn = {ex, ey, ez};
        for (Path p : paths) {
            if (p.weight() < SEED_WEIGHT && p != heaviest) continue;
            for (double fraction : new double[]{0.5, 1.0 / 3}) {
                Candidate c = fixedPoint(p, fraction, spawn, speed, sx, sy, sz, leadTicks, null);
                if (c != null) candidates.add(c);
            }
        }
        Candidate mean = fixedPoint(null, 0.5, spawn, speed, sx, sy, sz, leadTicks, paths);
        if (mean != null) candidates.add(mean);

        if (prevAim != null) {
            Shot held = ArrowFlight.aim(prevAim[0] - ex, prevAim[1] - ey, prevAim[2] - ez, speed, sx, sy, sz);
            if (held != null) candidates.add(new Candidate(held, prevAim.clone()));
        }

        Launch launch = new Launch(spawn, speed, sx, sy, sz, leadTicks);
        Scored best = null, near = null;
        for (Candidate c : candidates) {
            if (blocked.between(spawn, c.point())) continue;
            double score = 0, expected = 0;
            Path top = null;
            Shot[] sideways = sideways(c.shot());
            int last = lastSegment(c.shot());
            double[][] nominal = flight(velocity(c.shot(), launch), last + 1);
            for (Path p : paths) {
                if (p.weight() < SCORE_WEIGHT && p != heaviest) continue;
                if (hits(p, nominal, launch)) {
                    score += p.weight();
                    if (top == null || p.weight() > top.weight()) top = p;
                }
                int crossing = crossing(p, nominal, launch);
                int first = Math.max(0, crossing - CROSSING_SLACK), end = Math.min(last, crossing + CROSSING_SLACK);
                double chance = 0;
                for (Shot s : sideways) chance += verticalChance(p, s, launch, first, end);
                expected += p.weight() * chance / sideways.length;
            }
            double[] centre = centre(heaviest, leadTicks + (int) Math.round(c.shot().ticks()), 0.5);
            Scored scored = new Scored(new Result(c.shot().yaw(), c.shot().pitch(), c.point()[0], c.point()[1],
                    c.point()[2], c.shot().ticks(), score, top != null ? top : heaviest, expected), expected,
                    dist(centre, c.point()));
            if (scored.beats(best)) best = scored;
            if (prevAim != null && dist(prevAim, c.point()) <= HOLD_RADIUS && scored.beats(near)) near = scored;
        }
        if (best == null) return null;
        if (prevAim != null && near != null && dist(prevAim, aimOf(best.result())) > HOLD_RADIUS
                && best.expected() - near.expected() < Math.min(HOP_MARGIN, best.expected() / 2)) {
            return near.result();
        }
        return best.result();
    }

    private static double[] aimOf(Result r) {
        return new double[]{r.aimX(), r.aimY(), r.aimZ()};
    }

    /**
     * The shot moved sideways over the spread offsets: yaw by v / cos(pitch), so that v is the sideways angle whatever
     * the pitch. Shot angles are in degrees, the offsets in radians.
     */
    private static Shot[] sideways(Shot s) {
        double cos = Math.max(Math.cos(Math.toRadians(s.pitch())), EPS);
        Shot[] out = new Shot[YAW_OFFSETS.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = new Shot(s.yaw() + Math.toDegrees(YAW_OFFSETS[i] / cos), s.pitch(), s.ticks());
        }
        return out;
    }

    /**
     * Chance that the pitch scatter keeps the (already sideways-moved) shot on the path, testing only segments
     * {@code first} to {@code last}: the scatter's probability over the interval of pitch offsets that hits. The
     * interval is the one holding the unmoved pitch, or else the hit nearest it; for practical shots there is only one.
     */
    private static double verticalChance(Path p, Shot s, Launch l, int first, int last) {
        if (!reachable(p, s, l, first, last)) return 0;
        double seed = Double.NaN;
        if (hitsAt(p, s, 0, l, first, last)) seed = 0;
        for (int i = 1; i <= PITCH_SCAN && Double.isNaN(seed); i++) {
            double u = PITCH_REACH * i / PITCH_SCAN;
            if (hitsAt(p, s, u, l, first, last)) seed = u;
            else if (hitsAt(p, s, -u, l, first, last)) seed = -u;
        }
        if (Double.isNaN(seed)) return 0;
        double hi = edge(p, s, l, first, last, seed, PITCH_REACH);
        double lo = edge(p, s, l, first, last, seed, -PITCH_REACH);
        return normalCdf(hi, PITCH_SD) - normalCdf(lo, PITCH_SD);
    }

    /**
     * False when no pitch offset within the reach can hit, judged sideways only. Horizontally the arrow is at
     * G(n) (c S d + s) after n ticks, with c the cosine of the pitch, d the yaw's direction and s the shooter's
     * motion, so it is linear in c: every pitch's segment lies inside the box around the segment's ends at the
     * smallest and largest c. When that box misses the path's box in every segment, so does every pitch.
     */
    private static boolean reachable(Path p, Shot s, Launch l, int first, int last) {
        double yr = Math.toRadians(s.yaw()), pr = Math.toRadians(s.pitch());
        double cLo = Math.min(Math.cos(pr - PITCH_REACH), Math.cos(pr + PITCH_REACH));
        double cHi = Math.abs(pr) <= PITCH_REACH ? 1 : Math.max(Math.cos(pr - PITCH_REACH), Math.cos(pr + PITCH_REACH));
        double dx = -Math.sin(yr) * l.speed(), dz = Math.cos(yr) * l.speed();
        double xLo = Math.min(cLo * dx, cHi * dx) + l.sx(), xHi = Math.max(cLo * dx, cHi * dx) + l.sx();
        double zLo = Math.min(cLo * dz, cHi * dz) + l.sz(), zHi = Math.max(cLo * dz, cHi * dz) + l.sz();
        double keep = 1 - ArrowFlight.DRAG, drag = Math.pow(ArrowFlight.DRAG, first);
        double half = WIDTH / 2 + INFLATE;
        for (int k = first; k <= last; k++) {
            double g0 = (1 - drag) / keep;
            drag *= ArrowFlight.DRAG;
            double g1 = (1 - drag) / keep;
            // G is never negative, so the extremes over the four corners are G times the velocity's extremes
            double minX = Math.min(g0 * xLo, g1 * xLo), maxX = Math.max(g0 * xHi, g1 * xHi);
            double minZ = Math.min(g0 * zLo, g1 * zLo), maxZ = Math.max(g0 * zHi, g1 * zHi);
            int i = Math.min(l.lead() + k + 1, p.x().length - 1);
            double bx = p.x()[i] - l.spawn()[0], bz = p.z()[i] - l.spawn()[2];
            if (maxX >= bx - half && minX <= bx + half && maxZ >= bz - half && minZ <= bz + half) return true;
        }
        return false;
    }

    /** End of the hit interval between a hitting offset and {@code limit}, the search's reach, by bisection. */
    private static double edge(Path p, Shot s, Launch l, int first, int last, double in, double limit) {
        if (hitsAt(p, s, limit, l, first, last)) return limit;
        double out = limit;
        while (Math.abs(out - in) > PITCH_TOLERANCE) {
            double mid = (in + out) / 2;
            if (hitsAt(p, s, mid, l, first, last)) in = mid;
            else out = mid;
        }
        return (in + out) / 2;
    }

    /** Whether the shot, its pitch moved by {@code pitchOffset} radians, hits the path in segments first to last. */
    private static boolean hitsAt(Path p, Shot s, double pitchOffset, Launch l, int first, int last) {
        Shot moved = new Shot(s.yaw(), s.pitch() + Math.toDegrees(pitchOffset), s.ticks());
        double[] v = velocity(moved, l);
        double drag = Math.pow(ArrowFlight.DRAG, first);
        double[] from = flightPoint(v[0], v[1], v[2], first, drag);
        for (int k = first; k <= last; k++) {
            drag *= ArrowFlight.DRAG;
            double[] to = flightPoint(v[0], v[1], v[2], k + 1, drag);
            if (segmentHits(p, k, from, to, l)) return true;
            from = to;
        }
        return false;
    }

    /** CDF of a normal distribution with mean 0 and the given SD. */
    static double normalCdf(double x, double sd) {
        return 0.5 * (1 + erf(x / (sd * Math.sqrt(2))));
    }

    /** Error function by Abramowitz and Stegun 7.1.26 (absolute error under 1.5e-7), mirrored for negative x. */
    private static double erf(double x) {
        double t = 1 / (1 + 0.3275911 * Math.abs(x));
        double poly = t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 + t * (-1.453152027 + t * 1.061405429))));
        double y = 1 - poly * Math.exp(-x * x);
        return x >= 0 ? y : -y;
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

    /** The last arrow move segment checked for a shot. */
    private static int lastSegment(Shot s) {
        return (int) Math.ceil(s.ticks()) + EXTRA_SEGMENTS;
    }

    /** Whether any segment of the flight ({@code points} at whole ticks from 0) crosses the path's box. */
    private static boolean hits(Path p, double[][] points, Launch l) {
        for (int k = 0; k + 1 < points.length; k++) if (segmentHits(p, k, points[k], points[k + 1], l)) return true;
        return false;
    }

    /**
     * The segment where the flight passes closest, horizontally, to the path's box centre at that segment's tick:
     * where a scattered shot can hit it.
     */
    private static int crossing(Path p, double[][] points, Launch l) {
        int best = 0;
        double bestDist = Double.MAX_VALUE;
        for (int k = 0; k + 1 < points.length; k++) {
            int i = Math.min(l.lead() + k + 1, p.x().length - 1);
            double dx = l.spawn()[0] + points[k + 1][0] - p.x()[i], dz = l.spawn()[2] + points[k + 1][2] - p.z()[i];
            double d = dx * dx + dz * dz;
            if (d < bestDist) {
                bestDist = d;
                best = k;
            }
        }
        return best;
    }

    /**
     * Whether the arrow's move from tick k to k + 1 crosses the path's box, inflated as the game does, at that tick.
     */
    private static boolean segmentHits(Path p, int k, double[] from, double[] to, Launch l) {
        int i = Math.min(l.lead() + k + 1, p.x().length - 1);
        double half = WIDTH / 2 + INFLATE;
        double[] lo = {p.x()[i] - half, p.y()[i] - INFLATE, p.z()[i] - half};
        double[] hi = {p.x()[i] + half, p.y()[i] + height(p) + INFLATE, p.z()[i] + half};
        return crosses(l.spawn(), from, to, lo, hi);
    }

    /** Launch velocity for the shot's look angles (degrees) with the shooter's motion added, as ArrowFlight.at. */
    private static double[] velocity(Shot s, Launch l) {
        double yr = Math.toRadians(s.yaw()), pr = Math.toRadians(s.pitch());
        return new double[]{-Math.sin(yr) * Math.cos(pr) * l.speed() + l.sx(), -Math.sin(pr) * l.speed() + l.sy(),
                Math.cos(yr) * Math.cos(pr) * l.speed() + l.sz()};
    }

    /** Arrow points relative to the spawn at whole ticks 0 to {@code ticks}. */
    private static double[][] flight(double[] v, int ticks) {
        double[][] out = new double[ticks + 1][];
        double drag = 1;
        for (int n = 0; n <= ticks; n++) {
            out[n] = flightPoint(v[0], v[1], v[2], n, drag);
            drag *= ArrowFlight.DRAG;
        }
        return out;
    }

    /**
     * Arrow point relative to the spawn after {@code n} whole ticks, in closed form ({@code dragPow} = DRAG^n), so a
     * few segments late in the flight cost no more than early ones. ArrowFlight.at moves by the velocity, then drags
     * it and adds gravity, so the velocity of tick i is DRAG^i v - GRAVITY G(i) with G(i) = (1 - DRAG^i) / (1 - DRAG),
     * and the point is v G(n) less GRAVITY times the sum of G(i) for i below n, (n - G(n)) / (1 - DRAG).
     */
    static double[] flightPoint(double vx, double vy, double vz, int n, double dragPow) {
        double keep = 1 - ArrowFlight.DRAG;
        double g = (1 - dragPow) / keep;
        return new double[]{vx * g, vy * g - ArrowFlight.GRAVITY * (n - g) / keep, vz * g};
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
