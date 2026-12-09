package dev.erebus.client.input;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the learned style as it reshapes a module's own profile, and the storage around it. */
class CameraStyleTest {
    private static final double FRAME_MS = 1000.0 / 120;
    /** A module's profile as Aim Lock builds it: the range's high end, its low end, and Aim Lock's own shape. */
    private static final MouseSim.Profile MODULE = new MouseSim.Profile(900, 25, 14, 0.15f, 0, 1.5f, 1e9f);

    @BeforeEach
    void reset() {
        CameraRecorder.stop();
        CameraRecorder.clear();
        CameraStyle.forget();
    }

    private static long nanos(double ms) {
        return (long) (ms * 1_000_000L);
    }

    private static CameraSample still(double ms) {
        return new CameraSample(nanos(ms), 0, 0, 0.15f, false);
    }

    /** A turn of {@code angle} degrees, its speed rising and falling like a hand's. */
    private static List<CameraSample> turn(double startMs, double angle, int frames) {
        List<CameraSample> out = new ArrayList<>(frames);
        double[] weight = new double[frames];
        double sum = 0;
        for (int i = 0; i < frames; i++) {
            weight[i] = Math.sin(Math.PI * (i + 0.5) / frames);
            sum += weight[i];
        }
        for (int i = 0; i < frames; i++) {
            out.add(new CameraSample(nanos(startMs + i * FRAME_MS), (float) (angle * weight[i] / sum), 0, 0.15f, false));
        }
        return out;
    }

    private static void addTurn(List<CameraSample> out, double startMs, double angle, int frames) {
        out.add(still(startMs - FRAME_MS));
        out.addAll(turn(startMs, angle, frames));
    }

    /** Five turns of different sizes with pauses between them: enough for a profile. */
    private static List<CameraSample> fiveTurns() {
        List<CameraSample> f = new ArrayList<>();
        addTurn(f, 20, 20, 12);
        addTurn(f, 400, 40, 12);
        addTurn(f, 800, 60, 12);
        addTurn(f, 1200, 90, 14);
        addTurn(f, 1600, 120, 16);
        return f;
    }

    /** A profile with the fields the shaping reads, for the cases a recording would be slow to produce. */
    private static CameraProfile style(double riseMs, double curve, double chance, double overshoot, double overshootMin) {
        return new CameraProfile(5, 5, 0, 800, 1200, (float) riseMs, (float) chance, (float) overshoot,
                (float) overshoot, (float) overshootMin, 40, (float) curve, 0.4f, 300, 500, 0.1f, 0.15f, List.of());
    }

    @Test
    void offKeepsTheModulesProfile() {
        CameraStyle.load(style(60, 0.1, 0.5, 2, 20).toJson());
        assertSame(MODULE, CameraStyle.shaped(MODULE, false));
    }

    @Test
    void nothingRecordedKeepsTheModulesProfile() {
        assertSame(MODULE, CameraStyle.shaped(MODULE, true));
    }

    @Test
    void theModulesTwoSpeedEndsAreKept() {
        CameraStyle.load(style(60, 0.1, 0.5, 2, 20).toJson());
        MouseSim.Profile shaped = CameraStyle.shaped(MODULE, true);
        assertEquals(900f, shaped.maxSpeed(), 0f); // the high end of the range
        assertEquals(25f, shaped.minSpeed(), 0f); // and the low one
        assertNotEquals(14f, shaped.ease(), 0f); // while the shape between them comes from the recording
    }

    @Test
    void theShapeComesFromTheRecording() {
        CameraStyle.load(style(60, 0.12, 0.4, 1.5, 30).toJson());
        MouseSim.Profile shaped = CameraStyle.shaped(MODULE, true);
        assertEquals(0.12f, shaped.curve(), 1e-6f);
        assertEquals(0.4f, shaped.overshootChance(), 1e-6f);
        assertEquals(1.5f, shaped.overshootDeg(), 1e-6f);
        assertEquals(30f, shaped.overshootMin(), 1e-6f);
    }

    @Test
    void aQuickHandGetsASnappierEase() {
        CameraStyle.load(style(30, 0.1, 0, 0, 0).toJson());
        float quick = CameraStyle.shaped(MODULE, true).ease();
        CameraStyle.load(style(120, 0.1, 0, 0, 0).toJson());
        float slow = CameraStyle.shaped(MODULE, true).ease();
        assertTrue(quick > slow);
        assertTrue(quick <= CameraStyle.MAX_EASE && slow >= CameraStyle.MIN_EASE);
    }

    @Test
    void aWildRecordingIsClampedToAShape() {
        CameraStyle.load(style(-20, 5, 4, 40, -5).toJson());
        MouseSim.Profile shaped = CameraStyle.shaped(MODULE, true);
        assertEquals(CameraStyle.MAX_CURVE, shaped.curve(), 1e-6f);
        assertEquals(1f, shaped.overshootChance(), 1e-6f);
        assertEquals(CameraStyle.MAX_OVERSHOOT_DEG, shaped.overshootDeg(), 1e-6f);
        assertEquals(0f, shaped.overshootMin(), 1e-6f);
        assertTrue(shaped.ease() >= CameraStyle.MIN_EASE && shaped.ease() <= CameraStyle.MAX_EASE);
    }

    @Test
    void learningKeepsTheStyle() {
        assertTrue(CameraStyle.learn(fiveTurns()).isPresent());
        assertNotNull(CameraStyle.profile());
        assertEquals(5, CameraStyle.profile().segments());
    }

    @Test
    void tooLittleMovementKeepsTheStyleThatWasThere() {
        CameraStyle.load(style(60, 0.1, 0.5, 2, 20).toJson());
        CameraProfile before = CameraStyle.profile();
        List<CameraSample> two = new ArrayList<>();
        addTurn(two, 20, 30, 10);
        addTurn(two, 400, 40, 10);
        assertTrue(CameraStyle.learn(two).isEmpty());
        assertSame(before, CameraStyle.profile());
    }

    @Test
    void aStyleIsSavedAndReadBack() {
        CameraProfile learned = CameraStyle.learn(fiveTurns()).orElseThrow();
        JsonObject json = CameraStyle.toJson();
        CameraStyle.forget();
        assertNull(CameraStyle.toJson());
        CameraStyle.load(json);
        assertEquals(learned.toJson().toString(), CameraStyle.profile().toJson().toString());
    }

    @Test
    void anOlderStyleFileIsIgnored() {
        JsonObject json = style(60, 0.1, 0.5, 2, 20).toJson();
        json.addProperty("version", CameraProfile.VERSION + 1);
        CameraStyle.load(json);
        assertNull(CameraStyle.profile());
    }

    @Test
    void aFileWithNoMovementInItIsNotAStyle() {
        // a truncated or hand-edited camera.json: right version, no turns. It must not become a live zero style.
        JsonObject empty = new JsonObject();
        empty.addProperty("version", CameraProfile.VERSION);
        CameraStyle.load(empty);
        assertNull(CameraStyle.profile());
    }

    @Test
    void aLearnedStyleReshapesWithItsOwnNumbers() {
        CameraProfile learned = CameraStyle.learn(fiveTurns()).orElseThrow();
        MouseSim.Profile shaped = CameraStyle.shaped(MODULE, true);
        assertEquals(900f, shaped.maxSpeed(), 0f);
        assertEquals(25f, shaped.minSpeed(), 0f);
        assertEquals(learned.curveP50(), shaped.curve(), 1e-6f);
        assertEquals(learned.overshootChance(), shaped.overshootChance(), 1e-6f);
        assertEquals(learned.overshootP50(), shaped.overshootDeg(), 1e-6f);
        assertEquals(learned.overshootMin(), shaped.overshootMin(), 1e-6f);
        assertTrue(shaped.ease() >= CameraStyle.MIN_EASE && shaped.ease() <= CameraStyle.MAX_EASE);
    }
}
