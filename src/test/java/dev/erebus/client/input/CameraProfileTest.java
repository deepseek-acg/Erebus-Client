package dev.erebus.client.input;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: turning a recording of a hand into the numbers that describe it. */
class CameraProfileTest {
    private static final double FRAME_MS = 1000.0 / 120;

    private static long nanos(double ms) {
        return (long) (ms * 1_000_000L);
    }

    /** A frame with no movement: a recording starts on one, and it is what separates two turns. */
    private static CameraSample still(double ms) {
        return new CameraSample(nanos(ms), 0, 0, 0.15f, false);
    }

    /** A turn of {@code angle} degrees (negative is left), its speed rising and falling like a hand's. */
    private static List<CameraSample> turn(double startMs, double angle, int frames, double pitchShare) {
        List<CameraSample> out = new ArrayList<>(frames);
        double[] weight = new double[frames];
        double sum = 0;
        for (int i = 0; i < frames; i++) {
            weight[i] = Math.sin(Math.PI * (i + 0.5) / frames);
            sum += weight[i];
        }
        for (int i = 0; i < frames; i++) {
            double step = angle * weight[i] / sum;
            out.add(new CameraSample(nanos(startMs + i * FRAME_MS), (float) step, (float) (step * pitchShare),
                    0.15f, false));
        }
        return out;
    }

    /** A still frame just before a turn, so its first frame is judged per frame rather than across the pause. */
    private static void addTurn(List<CameraSample> out, double startMs, double angle, int frames, double pitchShare) {
        out.add(still(startMs - FRAME_MS));
        out.addAll(turn(startMs, angle, frames, pitchShare));
    }

    /** Five turns of different sizes, one of which overshoots, with pauses between them. */
    private static List<CameraSample> fiveTurns() {
        List<CameraSample> f = new ArrayList<>();
        addTurn(f, 20, 20, 12, 0);
        addTurn(f, 400, 40, 12, 0);
        addTurn(f, 800, 60, 12, 0);
        // the 60-degree turn went four degrees past and came back
        f.addAll(turn(800 + 12 * FRAME_MS, -4, 3, 0));
        addTurn(f, 1400, 90, 14, 0);
        addTurn(f, 2000, 120, 16, 0);
        return f;
    }

    @Test
    void oneTurnIsOneFlick() {
        List<CameraSample> f = new ArrayList<>();
        addTurn(f, 20, 60, 12, 0);
        List<CameraProfile.Segment> segments = CameraProfile.segment(f);
        assertEquals(1, segments.size());
        CameraProfile.Segment s = segments.get(0);
        assertEquals(CameraProfile.Kind.FLICK, s.kind());
        assertEquals(60, s.angle(), 0.01);
        assertEquals(60, s.netYaw(), 0.01);
        assertEquals(0, s.curve(), 1e-6);
        assertEquals(0, s.overshootDeg(), 1e-6);
        // a 60-degree turn in a tenth of a second: the fastest frame is the middle of the ramp
        assertEquals(932, s.peakSpeed(), 5);
        assertEquals(33.3, s.riseMs(), 0.5);
    }

    @Test
    void aPauseSplitsTwoTurns() {
        List<CameraSample> f = new ArrayList<>();
        addTurn(f, 20, 30, 8, 0);
        addTurn(f, 500, -40, 8, 0);
        List<CameraProfile.Segment> segments = CameraProfile.segment(f);
        assertEquals(2, segments.size());
        assertEquals(30, segments.get(0).angle(), 0.1);
        assertEquals(40, segments.get(1).angle(), 0.1);
        assertTrue(segments.get(0).netYaw() > 0);
        assertTrue(segments.get(1).netYaw() < 0); // the other way
        assertTrue(segments.get(1).startNanos() - segments.get(0).endNanos() > 300_000_000L);
    }

    @Test
    void aSnapBackIsTwoTurnsNotNone() {
        List<CameraSample> f = new ArrayList<>();
        f.add(still(0));
        f.addAll(turn(FRAME_MS, 40, 8, 0)); // forty right
        f.addAll(turn(FRAME_MS + 8 * FRAME_MS, -40, 8, 0)); // and straight back the way it came
        List<CameraProfile.Segment> segments = CameraProfile.segment(f);
        assertEquals(2, segments.size());
        assertEquals(40, segments.get(0).angle(), 0.1);
        assertEquals(40, segments.get(1).angle(), 0.1);
        assertTrue(segments.get(0).netYaw() > 0);
        assertTrue(segments.get(1).netYaw() < 0);
    }

    @Test
    void aReturnBiggerThanAnOvershootIsItsOwnTurn() {
        List<CameraSample> f = new ArrayList<>();
        f.add(still(0));
        f.addAll(turn(FRAME_MS, 40, 8, 0));
        f.addAll(turn(FRAME_MS + 8 * FRAME_MS, -30, 8, 0));
        List<CameraProfile.Segment> segments = CameraProfile.segment(f);
        assertEquals(2, segments.size());
        assertEquals(40, segments.get(0).angle(), 0.1);
        assertEquals(30, segments.get(1).angle(), 0.1);
    }

    @Test
    void anOvershootIsMeasuredAsOneTurnNotTwo() {
        List<CameraSample> f = new ArrayList<>();
        addTurn(f, 20, 33, 10, 0); // out to 33
        f.addAll(turn(20 + 10 * FRAME_MS, -3, 3, 0)); // and straight back by 3
        List<CameraProfile.Segment> segments = CameraProfile.segment(f);
        assertEquals(1, segments.size());
        CameraProfile.Segment s = segments.get(0);
        assertEquals(CameraProfile.Kind.FLICK, s.kind());
        assertEquals(30, s.angle(), 0.05);
        assertEquals(33, s.angle() + s.overshootDeg(), 0.05);
        assertEquals(3, s.overshootDeg(), 0.05);
        assertTrue(s.correctionMs() > 0);
        assertEquals(1, s.reversals());
    }

    @Test
    void aBowedPathIsMeasured() {
        List<CameraSample> f = new ArrayList<>();
        f.add(still(0));
        int frames = 20;
        double yaw = 60.0 / frames;
        for (int i = 0; i < frames; i++) {
            double pitch = 1.2 * Math.sin(2 * Math.PI * (i + 0.5) / frames); // up and back down, a few degrees
            f.add(new CameraSample(nanos(FRAME_MS + i * FRAME_MS), (float) yaw, (float) pitch, 0.15f, false));
        }
        List<CameraProfile.Segment> segments = CameraProfile.segment(f);
        assertEquals(1, segments.size());
        assertTrue(segments.get(0).curve() > 0.01);
        assertTrue(segments.get(0).curve() < 0.2);
    }

    @Test
    void aSlowSmallTurnIsTracking() {
        List<CameraSample> f = new ArrayList<>();
        addTurn(f, 20, 8, 60, 0.3); // eight degrees over half a second
        List<CameraProfile.Segment> segments = CameraProfile.segment(f);
        assertEquals(1, segments.size());
        assertEquals(CameraProfile.Kind.TRACKING, segments.get(0).kind());
        assertTrue(segments.get(0).noise() > 0);
    }

    @Test
    void aNudgeIsNotATurn() {
        List<CameraSample> f = new ArrayList<>();
        addTurn(f, 20, 1, 3, 0); // one degree in 17 ms
        assertEquals(0, CameraProfile.segment(f).size());
    }

    @Test
    void learningRefusesTooLittleMovement() {
        List<CameraSample> two = new ArrayList<>();
        addTurn(two, 20, 30, 10, 0);
        addTurn(two, 400, 40, 10, 0);
        assertTrue(CameraProfile.learn(two).isEmpty());

        Optional<CameraProfile> p = CameraProfile.learn(fiveTurns());
        assertTrue(p.isPresent());
    }

    @Test
    void aSnapBackDoesNotBecomeAPause() {
        List<CameraSample> f = fiveTurns();
        // a snap back after the last turn: its two halves are a frame apart, which is not a pause between turns
        f.addAll(turn(2600, 40, 8, 0));
        f.addAll(turn(2600 + 8 * FRAME_MS, -40, 8, 0));
        CameraProfile p = CameraProfile.learn(f).orElseThrow();
        assertEquals(7, p.segments());
        assertTrue(p.pauseP50() > 300);
    }

    @Test
    void aScopedRecordingIsNotLearned() {
        List<CameraSample> scoped = new ArrayList<>();
        for (CameraSample s : fiveTurns()) {
            scoped.add(new CameraSample(s.atNanos(), s.dYaw(), s.dPitch(), s.degreesPerCount(), true));
        }
        assertTrue(CameraProfile.learn(scoped).isEmpty());
    }

    @Test
    void theProfileDescribesTheTurns() {
        CameraProfile p = CameraProfile.learn(fiveTurns()).orElseThrow();
        assertEquals(5, p.segments());
        assertEquals(5, p.flicks());
        assertEquals(0, p.tracking());
        assertEquals(0.2, p.overshootChance(), 1e-6); // one of the five
        assertEquals(4, p.overshootP50(), 0.05); // the 60-degree turn went four past and came back
        assertEquals(60, p.overshootMin(), 0.5); // the smallest turn seen to overshoot, out to where it went
        assertTrue(p.correctionMs() > 0);
        assertTrue(p.flickPeakP50() > 300);
        assertTrue(p.riseMs() > 0);
        assertTrue(p.pauseP50() > 300 && p.pauseP50() < 500);
        assertEquals(0.15, p.degreesPerCount(), 1e-6);
        assertEquals(0.5, p.curveAtP50(), 1e-6); // straight turns bow nowhere, so the middle is kept
        assertEquals(0, p.bendP50(), 1e-6);
        assertEquals(0.5, p.bendAtP50(), 1e-6);

        // 20 and 40 in the 15-45 bucket; 60 in 45-90; 90 and 120 in 90+
        assertEquals(2, p.durationVsAngle().get(1).count());
        assertEquals(1, p.durationVsAngle().get(2).count());
        assertEquals(2, p.durationVsAngle().get(3).count());
    }

    @Test
    void theAxisRatioIsPitchOverYaw() {
        List<CameraSample> f = new ArrayList<>();
        addTurn(f, 20, 30, 12, 1); // as much pitch as yaw
        addTurn(f, 400, 40, 12, 1);
        addTurn(f, 800, 50, 12, 1);
        CameraProfile p = CameraProfile.learn(f).orElseThrow();
        assertEquals(1, p.axisRatio(), 1e-6);
    }

    @Test
    void theBowPeakIsWhereThePathBowsMost() {
        List<CameraSample> f = new ArrayList<>();
        int frames = 12;
        for (int t = 0; t < 3; t++) {
            double start = 20 + t * 400;
            f.add(still(start - FRAME_MS));
            double top = (1.0 / 3.0) * (2.0 / 3.0) * (2.0 / 3.0);
            double prev = 0;
            for (int i = 0; i < frames; i++) {
                double p = (i + 1.0) / frames;
                double at = 4 * p * (1 - p) * (1 - p) / top; // path is widest a third of the way through
                f.add(new CameraSample(nanos(start + i * FRAME_MS), (float) (30.0 / frames),
                        (float) (at - prev), 0.15f, false));
                prev = at;
            }
        }
        CameraProfile p = CameraProfile.learn(f).orElseThrow();
        assertTrue(p.curveAtP50() > 0.25 && p.curveAtP50() < 0.42, "peak at " + p.curveAtP50());
    }

    @Test
    void anOlderProfileWithoutABowPeakGetsTheDefaultOne() {
        JsonObject json = CameraProfile.learn(fiveTurns()).orElseThrow().toJson();
        json.remove("curveAtP50");
        json.remove("bendP50");
        json.remove("bendAtP50");
        CameraProfile read = CameraProfile.fromJson(json);
        assertNotNull(read);
        assertEquals(TurnShape.DEFAULT_CURVE_PEAK, read.curveAtP50(), 1e-6);
        assertEquals(0, read.bendP50(), 1e-6);
        assertEquals(TurnShape.DEFAULT_CURVE_PEAK, read.bendAtP50(), 1e-6);
    }

    @Test
    void theBendIsMeasuredFromTheFrameDirection() {
        // ten yaw steps of 3 degrees, with sideways pitch steps of +1.2 early and -1.2 late (net sideways 0):
        // the strongest sideways direction is 1.2 / 3 = 0.4, at the first of the three positive frames
        List<CameraSample> f = new ArrayList<>();
        f.add(still(0));
        for (int i = 0; i < 10; i++) {
            double pitch = i >= 2 && i <= 4 ? 1.2 : i >= 5 && i <= 7 ? -1.2 : 0;
            f.add(new CameraSample(nanos(FRAME_MS + i * FRAME_MS), 3f, (float) pitch, 0.15f, false));
        }
        CameraProfile.Segment s = CameraProfile.segment(f).get(0);
        assertEquals(0.4, s.bend(), 1e-6);
        assertEquals(2.0 / 9.0, s.bendAt(), 0.06);
        CameraProfile p = CameraProfile.learn(fiveTurnsFrom(30, 40, 50)).orElseThrow();
        assertTrue(p.bendP50() >= 0);
    }

    private static List<CameraSample> fiveTurnsFrom(double... angles) {
        List<CameraSample> f = new ArrayList<>();
        double start = 20;
        for (double angle : angles) {
            addTurn(f, start, angle, 10, 0);
            start += 300;
        }
        return f;
    }

    @Test
    void aProfileSurvivesBeingSavedAndRead() {
        CameraProfile p = CameraProfile.learn(fiveTurns()).orElseThrow();
        JsonObject json = p.toJson();
        CameraProfile read = CameraProfile.fromJson(json);
        assertNotNull(read);
        assertEquals(json.toString(), read.toJson().toString());
    }

    @Test
    void aProfileFromAnotherVersionIsIgnored() {
        CameraProfile p = CameraProfile.learn(fiveTurns()).orElseThrow();
        JsonObject json = p.toJson();
        json.addProperty("version", CameraProfile.VERSION + 1);
        assertNull(CameraProfile.fromJson(json));
        assertNull(CameraProfile.fromJson(null));
    }
}
