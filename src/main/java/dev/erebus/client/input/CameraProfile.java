package dev.erebus.client.input;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * What a player's own camera movement looks like, learned from a recording of it: distributions rather than a path.
 *
 * <p>A recording is segmented into turns first ({@link #segment}): a burst of movement followed by a pause, split
 * again where the hand really turns around (a snap back is its own turn; a few degrees past the target and back stay
 * one turn with an overshoot). A long, small turn, or one that changes direction more than once, is tracking rather
 * than a flick. Each segment is measured for peak speed, how quickly it gets going, how far it bows, whether it
 * overshot and by how much, how much of the pitch and yaw it used, and how much the hand shook. The profile is those
 * measurements, not the frames: it survives a sensitivity change and can never be replayed against a target that has
 * already moved.
 *
 * <p>Pure: no game state, no Minecraft classes, so every number here is unit-testable without a client.
 * {@link CameraStyle} applies one at the {@link MouseSim#aim} seam; this record only describes the movement.
 */
public record CameraProfile(
        int segments, int flicks, int tracking,
        float flickPeakP50, float flickPeakP90, float riseMs,
        float overshootChance, float overshootP50, float overshootP90, float overshootMin,
        float correctionMs, float curveP50, float curveAtP50, float bendP50, float bendAtP50, float axisRatio,
        float pauseP50, float pauseP90, float trackingSigma, float degreesPerCount,
        List<Bucket> durationVsAngle) {

    /** Bumped when the meaning of a field changes, so an old profile is ignored rather than misread. */
    public static final int VERSION = 1;

    /** A movement frame this long after the last one is a pause, not part of the same turn. */
    static final double GAP_MS = 120;
    /** Shorter, or smaller, than this is a nudge or noise, not a turn. */
    static final double MIN_SEGMENT_MS = 40;
    static final double MIN_SEGMENT_DEGREES = 1.5;
    /** Below this speed a frame is a drift, however far the mouse counts quantise it. */
    static final double MIN_SPEED = 8;
    /** A slow, small turn is tracking rather than a flick; so is one that changes direction more than once. */
    static final double TRACKING_ANGLE = 10;
    static final double TRACKING_MS = 250;
    /** An overshoot smaller than this is not counted as one. */
    static final double OVERSHOOT_DEG = 0.3;
    /** A return past the turn is an overshoot only up to this much: beyond it, the hand turned around, not corrected. */
    static final double OVERSHOOT_ALLOWANCE = 2;
    /** Enough movement to say anything about the player's style: three turns, at least two of them flicks. */
    public static final int MIN_SEGMENTS = 3;
    public static final int MIN_FLICKS = 2;

    public CameraProfile {
        durationVsAngle = List.copyOf(durationVsAngle);
    }

    /** One kind of turn. */
    public enum Kind {
        /** A deliberate turn: fast, and usually one movement with at most a correction. */
        FLICK,
        /** A slow correction or following a target, which is what the hand's noise shows in. */
        TRACKING
    }

    /**
     * One turn, measured.
     *
     * @param angle       how far the view ended up turning, in degrees
     * @param netYaw      the same turn's yaw, signed: which way it went
     * @param durationMs  from the first moving frame to the last
     * @param peakSpeed   fastest frame, degrees per second
     * @param riseMs      time from the start to 90% of the peak speed
     * @param curve       the widest sideways bow of the path, as a fraction of the turn
     * @param curveAt     where that widest bow falls, as a share of the turn from 0 to 1 (0.5 when straight)
     * @param bend        strongest sideways direction of a frame against the net direction (dimensionless slope)
     * @param bendAt      where that strongest bend falls, as a share of the turn from 0 to 1 (0.5 when straight)
     * @param overshootDeg how far past the endpoint the path went before coming back
     * @param correctionMs time from that furthest point to the end
     * @param axisRatio   pitch used over yaw used
     * @param reversals   how many times the movement changed direction
     * @param noise       frame-to-frame shake about the mean movement, in degrees per frame
     */
    public record Segment(Kind kind, long startNanos, long endNanos, double angle, double netYaw, double durationMs,
                          double peakSpeed, double riseMs, double curve, double curveAt, double bend, double bendAt,
                          double overshootDeg, double correctionMs, double axisRatio, int reversals, double noise) {
    }

    /** Median duration of the flicks in one range of turn sizes. */
    public record Bucket(double fromAngle, double toAngle, double medianMs, int count) {
    }

    /**
     * Splits a recording into turns, dropping nudges and pauses, and measures each one. Pure, so the thresholds can
     * be exercised with synthetic movement.
     */
    public static List<Segment> segment(List<CameraSample> frames) {
        List<Segment> out = new ArrayList<>();
        if (frames == null || frames.size() < 2) return out;
        int start = -1, last = -1;
        for (int i = 0; i < frames.size(); i++) {
            if (!moving(frames, i)) continue;
            if (start < 0) {
                start = i;
                last = i;
                continue;
            }
            if (frames.get(i).atNanos() - frames.get(last).atNanos() >= GAP_MS * 1_000_000.0) {
                split(out, frames, start, last);
                start = i;
            }
            last = i;
        }
        if (start >= 0) split(out, frames, start, last);
        return out;
    }

    /**
     * Adds the burst {@code start..last}, split where the hand turned around. A return of more than a small overshoot
     * allowance is its own turn (a snap back to where the aim came from); a few degrees past the target and back stay
     * in one turn, measured as an overshoot.
     */
    private static void split(List<Segment> out, List<CameraSample> frames, int start, int last) {
        int from = start;
        while (from <= last) {
            int peak = turningPoint(frames, from, last);
            // a peak with a single frame after it is not a turn of its own: fold that frame in as a correction
            if (peak < 0 || peak >= last - 1) {
                add(out, frames, from, last);
                return;
            }
            if (peak > from) add(out, frames, from, peak);
            from = peak + 1;
        }
    }

    /** The frame where the burst had gone furthest before giving more than an overshoot allowance back, or -1. */
    private static int turningPoint(List<CameraSample> frames, int start, int last) {
        double sumYaw = 0, sumPitch = 0, furthest = 0;
        int at = -1;
        for (int i = start; i <= last; i++) {
            CameraSample s = frames.get(i);
            sumYaw += s.dYaw();
            sumPitch += s.dPitch();
            double net = Math.hypot(sumYaw, sumPitch);
            if (net > furthest) {
                furthest = net;
                at = i;
            }
            if (furthest >= MIN_SEGMENT_DEGREES && furthest - net > Math.max(OVERSHOOT_ALLOWANCE, furthest * 0.25)) {
                return at;
            }
        }
        return -1;
    }

    /**
     * Learns a profile, or says there was not enough movement to describe a style: three turns at least, two of them
     * flicks.
     */
    public static Optional<CameraProfile> learn(List<CameraSample> frames) {
        if (frames == null) return Optional.empty();
        // a spyglass divides the turn by eight by design: a scoped pan is not one of the player's flicks. Dropping
        // those frames leaves a gap where the pan was, which reads as a pause between the turns either side: the hand
        // was aiming through a scope, not flicking, and that is the pause it should contribute.
        List<CameraSample> usable = new ArrayList<>(frames.size());
        for (CameraSample s : frames) if (!s.scoped()) usable.add(s);
        List<Segment> all = segment(usable);
        if (all.size() < MIN_SEGMENTS) return Optional.empty();
        List<Segment> flicks = new ArrayList<>(), tracking = new ArrayList<>();
        for (Segment s : all) (s.kind() == Kind.FLICK ? flicks : tracking).add(s);
        if (flicks.size() < MIN_FLICKS) return Optional.empty();

        double[] peaks = flicks.stream().mapToDouble(Segment::peakSpeed).sorted().toArray();
        double[] rises = flicks.stream().mapToDouble(Segment::riseMs).sorted().toArray();
        double[] curves = flicks.stream().mapToDouble(Segment::curve).sorted().toArray();
        double[] curveAts = flicks.stream().mapToDouble(Segment::curveAt).sorted().toArray();
        double[] bends = flicks.stream().mapToDouble(Segment::bend).sorted().toArray();
        double[] bendAts = flicks.stream().mapToDouble(Segment::bendAt).sorted().toArray();
        double[] ratios = flicks.stream().mapToDouble(Segment::axisRatio).sorted().toArray();
        List<Segment> over = new ArrayList<>();
        for (Segment s : flicks) if (s.overshootDeg() > OVERSHOOT_DEG) over.add(s);
        double[] overs = over.stream().mapToDouble(Segment::overshootDeg).sorted().toArray();
        double[] corrections = over.stream().mapToDouble(Segment::correctionMs).sorted().toArray();
        double[] shakes = tracking.stream().mapToDouble(Segment::noise).sorted().toArray();

        // only real pauses: the boundary a reversal split makes is a frame apart, not a pause between turns
        List<Double> gaps = new ArrayList<>();
        for (int i = 1; i < all.size(); i++) {
            double gap = (all.get(i).startNanos() - all.get(i - 1).endNanos()) / 1e6;
            if (gap >= GAP_MS) gaps.add(gap);
        }
        double[] pauses = gaps.stream().mapToDouble(Double::doubleValue).sorted().toArray();

        double[] perCount = new double[usable.size()];
        for (int i = 0; i < usable.size(); i++) perCount[i] = usable.get(i).degreesPerCount();
        Arrays.sort(perCount);

        // the smallest turn that was seen to overshoot, out to the point it went past: below it, this hand has not
        double overshootMin = Double.POSITIVE_INFINITY;
        for (Segment s : over) overshootMin = Math.min(overshootMin, s.angle() + s.overshootDeg());
        if (over.isEmpty()) overshootMin = 0;

        return Optional.of(new CameraProfile(
                all.size(), flicks.size(), tracking.size(),
                (float) percentile(peaks, 0.5), (float) percentile(peaks, 0.9), (float) percentile(rises, 0.5),
                (float) over.size() / flicks.size(), (float) percentile(overs, 0.5), (float) percentile(overs, 0.9),
                (float) overshootMin, (float) percentile(corrections, 0.5), (float) percentile(curves, 0.5),
                (float) percentile(curveAts, 0.5), (float) percentile(bends, 0.5),
                (float) percentile(bendAts, 0.5), (float) percentile(ratios, 0.5),
                (float) percentile(pauses, 0.5), (float) percentile(pauses, 0.9),
                (float) percentile(shakes, 0.5), (float) percentile(perCount, 0.5),
                buckets(flicks)));
    }

    /** The flicks split by how big a turn they were: how long a 30-degree turn takes is not a 120-degree one. */
    private static List<Bucket> buckets(List<Segment> flicks) {
        double[] edges = {0, 15, 45, 90, 360};
        List<Bucket> out = new ArrayList<>(edges.length - 1);
        for (int b = 0; b < edges.length - 1; b++) {
            double from = edges[b], to = edges[b + 1];
            double[] durations = flicks.stream()
                    .filter(s -> s.angle() >= from && s.angle() < to)
                    .mapToDouble(Segment::durationMs).sorted().toArray();
            out.add(new Bucket(from, to, percentile(durations, 0.5), durations.length));
        }
        return out;
    }

    /** Whether the frame at {@code i} is a real movement rather than a drift or a quantised zero. */
    private static boolean moving(List<CameraSample> frames, int i) {
        if (i == 0) return false; // no interval to judge it by
        CameraSample a = frames.get(i - 1), b = frames.get(i);
        long span = b.atNanos() - a.atNanos();
        if (span <= 0) return false;
        double distance = Math.hypot(b.dYaw(), b.dPitch());
        double floor = Math.max(0.02, b.degreesPerCount() * 0.5); // half a mouse count
        return distance >= floor && distance / (span / 1e9) >= MIN_SPEED;
    }

    private static void add(List<Segment> out, List<CameraSample> frames, int start, int last) {
        Segment s = measure(frames, start, last);
        if (s != null) out.add(s);
    }

    /** Measures the frames {@code start..last}; null when the burst is too short or too small to be a turn. */
    private static Segment measure(List<CameraSample> frames, int start, int last) {
        int n = last - start + 1;
        if (n < 2) return null;
        long t0 = frames.get(start).atNanos();
        double durationMs = (frames.get(last).atNanos() - t0) / 1e6;
        if (durationMs < MIN_SEGMENT_MS) return null;

        double[] dYaw = new double[n], dPitch = new double[n], atMs = new double[n];
        for (int k = 0; k < n; k++) {
            CameraSample s = frames.get(start + k);
            dYaw[k] = s.dYaw();
            dPitch[k] = s.dPitch();
            atMs[k] = (s.atNanos() - t0) / 1e6;
        }

        double sumYaw = 0, sumPitch = 0, absYaw = 0, absPitch = 0, peak = 0;
        double[] pathYaw = new double[n], pathPitch = new double[n];
        int reversals = 0;
        double lastYaw = 0, lastPitch = 0;
        boolean hasDirection = false;
        for (int k = 0; k < n; k++) {
            sumYaw += dYaw[k];
            sumPitch += dPitch[k];
            absYaw += Math.abs(dYaw[k]);
            absPitch += Math.abs(dPitch[k]);
            pathYaw[k] = sumYaw;
            pathPitch[k] = sumPitch;
            if (k > 0) {
                double seconds = (atMs[k] - atMs[k - 1]) / 1000;
                if (seconds > 0) peak = Math.max(peak, Math.hypot(dYaw[k], dPitch[k]) / seconds);
            }
            double magnitude = Math.hypot(dYaw[k], dPitch[k]);
            boolean real = magnitude >= Math.max(0.05, frames.get(start + k).degreesPerCount()); // a whole count
            if (real) {
                if (hasDirection && dYaw[k] * lastYaw + dPitch[k] * lastPitch < 0) reversals++;
                lastYaw = dYaw[k];
                lastPitch = dPitch[k];
                hasDirection = true;
            }
        }
        double angle = Math.hypot(sumYaw, sumPitch);
        if (angle < MIN_SEGMENT_DEGREES) return null;

        // the path against the straight line from its start to its end: how far it bowed, where, and how far past it
        double ex = sumYaw / angle, ey = sumPitch / angle;
        double widest = 0, furthest = Double.NEGATIVE_INFINITY;
        int widestAt = 0, furthestAt = 0;
        for (int k = 0; k < n; k++) {
            double sideways = Math.abs(pathYaw[k] * ey - pathPitch[k] * ex);
            if (sideways > widest) {
                widest = sideways;
                widestAt = k;
            }
            double along = pathYaw[k] * ex + pathPitch[k] * ey;
            if (along > furthest) {
                furthest = along;
                furthestAt = k;
            }
        }
        double overshoot = Math.max(0, furthest - angle);
        double correctionMs = overshoot > 0 ? durationMs - atMs[furthestAt] : 0;
        // a straight turn has no bow to place: the middle leaves the shape unchanged
        double curveAt = widest > 0 && durationMs > 0 ? atMs[widestAt] / durationMs : 0.5;
        // the strongest sideways direction of a single frame against the net direction: the bend that makes the bow
        double bend = 0, bendAt = 0.5, stepScale = angle / Math.max(1, n - 1);
        for (int k = 0; k < n; k++) {
            double alongStep = dYaw[k] * ex + dPitch[k] * ey;
            if (alongStep <= Math.max(1e-6, stepScale * 0.25)) continue; // pauses and reversals do not bend a turn
            double slope = Math.abs(-dYaw[k] * ey + dPitch[k] * ex) / alongStep;
            if (slope > bend) {
                bend = slope;
                bendAt = durationMs > 0 ? atMs[k] / durationMs : 0.5;
            }
        }

        double rise = 0;
        if (peak > 0) {
            for (int k = 1; k < n; k++) {
                double seconds = (atMs[k] - atMs[k - 1]) / 1000;
                if (seconds > 0 && Math.hypot(dYaw[k], dPitch[k]) / seconds >= 0.9 * peak) {
                    rise = atMs[k];
                    break;
                }
            }
        }

        double meanYaw = sumYaw / n, meanPitch = sumPitch / n, shake = 0;
        for (int k = 0; k < n; k++) {
            double yy = dYaw[k] - meanYaw, pp = dPitch[k] - meanPitch;
            shake += yy * yy + pp * pp;
        }
        double noise = Math.sqrt(shake / n);

        boolean tracking = reversals >= 2 || (angle < TRACKING_ANGLE && durationMs > TRACKING_MS);
        return new Segment(tracking ? Kind.TRACKING : Kind.FLICK, t0, frames.get(last).atNanos(), angle, sumYaw,
                durationMs, peak, rise, widest / angle, curveAt, bend, bendAt, overshoot, correctionMs,
                Math.min(10, absPitch / Math.max(absYaw, 0.1)), reversals, noise);
    }

    /** Linear-interpolated percentile of a sorted array; 0 when it is empty. */
    static double percentile(double[] sorted, double p) {
        if (sorted.length == 0) return 0;
        if (sorted.length == 1) return sorted[0];
        double pos = p * (sorted.length - 1);
        int lo = (int) Math.floor(pos), hi = (int) Math.ceil(pos);
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo);
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("version", VERSION);
        o.addProperty("segments", segments);
        o.addProperty("flicks", flicks);
        o.addProperty("tracking", tracking);
        o.addProperty("flickPeakP50", flickPeakP50);
        o.addProperty("flickPeakP90", flickPeakP90);
        o.addProperty("riseMs", riseMs);
        o.addProperty("overshootChance", overshootChance);
        o.addProperty("overshootP50", overshootP50);
        o.addProperty("overshootP90", overshootP90);
        o.addProperty("overshootMin", overshootMin);
        o.addProperty("correctionMs", correctionMs);
        o.addProperty("curveP50", curveP50);
        o.addProperty("curveAtP50", curveAtP50);
        o.addProperty("bendP50", bendP50);
        o.addProperty("bendAtP50", bendAtP50);
        o.addProperty("axisRatio", axisRatio);
        o.addProperty("pauseP50", pauseP50);
        o.addProperty("pauseP90", pauseP90);
        o.addProperty("trackingSigma", trackingSigma);
        o.addProperty("degreesPerCount", degreesPerCount);
        JsonArray durations = new JsonArray();
        for (Bucket b : durationVsAngle) {
            JsonObject bo = new JsonObject();
            bo.addProperty("from", b.fromAngle());
            bo.addProperty("to", b.toAngle());
            bo.addProperty("ms", b.medianMs());
            bo.addProperty("n", b.count());
            durations.add(bo);
        }
        o.add("durationVsAngle", durations);
        return o;
    }

    /** Reads a profile, or null when it is missing, malformed or from another version. */
    public static CameraProfile fromJson(JsonObject o) {
        if (o == null) return null;
        JsonElement version = o.get("version");
        if (version == null || !version.isJsonPrimitive() || !version.getAsJsonPrimitive().isNumber()
                || version.getAsInt() != VERSION) {
            return null;
        }
        List<Bucket> buckets = new ArrayList<>();
        if (o.has("durationVsAngle") && o.get("durationVsAngle").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("durationVsAngle")) {
                if (!e.isJsonObject()) continue;
                JsonObject b = e.getAsJsonObject();
                buckets.add(new Bucket(number(b, "from"), number(b, "to"), number(b, "ms"), (int) number(b, "n")));
            }
        }
        CameraProfile profile = new CameraProfile(
                (int) number(o, "segments"), (int) number(o, "flicks"), (int) number(o, "tracking"),
                (float) number(o, "flickPeakP50"), (float) number(o, "flickPeakP90"), (float) number(o, "riseMs"),
                (float) number(o, "overshootChance"), (float) number(o, "overshootP50"),
                (float) number(o, "overshootP90"), (float) number(o, "overshootMin"),
                (float) number(o, "correctionMs"), (float) number(o, "curveP50"),
                (float) number(o, "curveAtP50", TurnShape.DEFAULT_CURVE_PEAK),
                (float) number(o, "bendP50", number(o, "curveP50")),
                (float) number(o, "bendAtP50", TurnShape.DEFAULT_CURVE_PEAK), (float) number(o, "axisRatio"),
                (float) number(o, "pauseP50"), (float) number(o, "pauseP90"), (float) number(o, "trackingSigma"),
                (float) number(o, "degreesPerCount"), buckets);
        // a file with a version but no movement in it is not a profile this version could have built: a truncated or
        // hand-edited camera.json must not become a live zero style that reshapes every turn
        if (profile.segments() < MIN_SEGMENTS || profile.flicks() < MIN_FLICKS) return null;
        return profile;
    }

    private static double number(JsonObject o, String key) {
        return number(o, key, 0);
    }

    private static double number(JsonObject o, String key, double fallback) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsDouble() : fallback;
    }
}
