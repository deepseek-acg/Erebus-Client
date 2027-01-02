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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the learned style as it reshapes a module's own profile, and the storage around it. */
class CameraStyleTest {
    private static final double FRAME_MS = 1000.0 / 120;
    /** A module's profile: the range's high end, its low end, and a shape of the module's own. */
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
    static CameraProfile style(double riseMs, double curve, double chance, double overshoot, double overshootMin) {
        return new CameraProfile(5, 5, 0, 800, 1200, (float) riseMs, (float) chance, (float) overshoot,
                (float) overshoot, (float) overshootMin, 40, (float) curve, 0.5f, (float) curve, 0.3f, 0.4f, 300, 500,
                0.1f, 0.15f, List.of());
    }

    /** A style with a chosen bend peak and correction time, for the two shapes that come from them. */
    private static CameraProfile styleWith(double bendAt, double correctionMs) {
        return new CameraProfile(5, 5, 0, 800, 1200, 60, 0.1f, 2, 2, 20, (float) correctionMs, 0.12f, 0.5f,
                0.12f, (float) bendAt, 0.4f, 300, 500, 0.1f, 0.15f, List.of());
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
        assertEquals(0.3f, shaped.curvePeak(), 1e-6f);
        assertEquals(0.4f, shaped.overshootChance(), 1e-6f);
        assertEquals(1.5f, shaped.overshootDeg(), 1e-6f);
        assertEquals(30f, shaped.overshootMin(), 1e-6f);
    }

    @Test
    void theBowIsTheRecordedArcAndNotItsMostCrookedFrame() {
        // an arc a tenth of the turn wide, with one frame of hand noise that went almost sideways
        CameraProfile p = new CameraProfile(5, 5, 0, 800, 1200, 60, 0, 0, 0, 0, 40, 0.1f, 0.5f, 0.9f, 0.3f, 0.4f,
                300, 500, 0.1f, 0.15f, List.of());
        CameraStyle.load(p.toJson());
        assertEquals(Math.PI * 0.1, CameraStyle.shaped(MODULE, true).curve(), 1e-5);
    }

    @Test
    void aFlowingTurnTakesItsEaseFromTheModuleWhenTheHandWasSlower() {
        CameraStyle.load(style(120, 0.1, 0.4, 1.5, 0).toJson()); // a hand that takes its time to get going
        MouseSim.Profile flowing = CameraStyle.shaped(MODULE.flowing(), true);
        assertEquals(MODULE.ease(), flowing.ease(), 0f, "how it gets going is the glide's, not a slower finish");
        assertEquals(0.4f, flowing.overshootChance(), 1e-6f);
        CameraStyle.load(style(30, 0.1, 0, 0, 0).toJson());
        assertTrue(CameraStyle.shaped(MODULE.flowing(), true).ease() > MODULE.ease(), "a quicker hand still counts");
    }

    @Test
    void theBendPeaksWhereTheRecordedBendDidWithinSafeBounds() {
        CameraStyle.load(styleWith(0.3, 40).toJson());
        assertEquals(0.3f, CameraStyle.shaped(MODULE, true).curvePeak(), 1e-6f);
        CameraStyle.load(styleWith(0.9, 40).toJson());
        assertEquals(TurnShape.MAX_CURVE_PEAK, CameraStyle.shaped(MODULE, true).curvePeak(), 1e-6f);
        CameraStyle.load(styleWith(0.01, 40).toJson());
        assertEquals(TurnShape.MIN_CURVE_PEAK, CameraStyle.shaped(MODULE, true).curvePeak(), 1e-6f);
    }

    @Test
    void aRecordedCorrectionCanSpeedTheReturnButNeverSlowIt() {
        CameraProfile quick = styleWith(0.36, 30);
        CameraProfile slow = styleWith(0.36, 1500);
        assertTrue(CameraStyle.correctionEase(14f, quick, true) > 14f);
        assertEquals(14f, CameraStyle.correctionEase(14f, slow, true), 1e-6f);
        assertEquals(14f, CameraStyle.correctionEase(14f, quick, false), 1e-6f);
        assertEquals(14f, CameraStyle.correctionEase(14f, null, true), 1e-6f);
        CameraStyle.load(quick.toJson());
        MouseSim.Profile shaped = CameraStyle.shaped(MODULE, true);
        assertTrue(shaped.correctionEase() > shaped.ease());
        assertEquals(shaped.correctionEase(), shaped.correcting().ease(), 1e-6f);
        CameraStyle.load(slow.toJson());
        shaped = CameraStyle.shaped(MODULE, true);
        assertEquals(shaped.ease(), shaped.correctionEase(), 1e-6f);
        assertSame(shaped, shaped.correcting());
    }

    @Test
    void aRunningTurnKeepsItsQuickerCorrectionProfileAcrossAimCalls() {
        MouseSim.Profile requested = new MouseSim.Profile(900, 25, 12, 0.1f, 1f, 2, 10, 0.36f, 30f);
        MouseSim.Profile first = MouseSim.profileFor(null, requested, true);
        assertSame(requested, first);
        MouseSim.Profile returning = first.correcting();
        assertEquals(30f, returning.ease(), 1e-6f);
        assertEquals(900f, returning.maxSpeed(), 1e-6f); // speed ends, bow and overshoot stay the turn's own
        assertEquals(25f, returning.minSpeed(), 1e-6f);
        assertEquals(0.1f, returning.curve(), 1e-6f);
        assertEquals(1f, returning.overshootChance(), 1e-6f);
        assertSame(returning, MouseSim.profileFor(returning, requested, false)); // a retarget mid-return keeps the ease
        assertSame(requested, MouseSim.profileFor(returning, requested, true));
        assertSame(returning, returning.correcting());
    }

    @Test
    void aPromptTurnKeepsItsDeadlineInARecordedStyle() {
        MouseSim.Profile prompt = MODULE.promptly();
        assertTrue(prompt.prompt() && prompt.correcting().prompt() && prompt.withSpeeds(1, 1).prompt());
        CameraStyle.load(style(120, 0.4, 1, 5, 0).toJson()); // slower than the module, and always overshooting
        assertFalse(CameraStyle.shaped(MODULE, true).prompt());
        MouseSim.Profile shaped = CameraStyle.shaped(prompt, true);
        assertTrue(shaped.prompt());
        assertEquals(0.4f, shaped.curve(), 1e-6f, "the bow is still the player's");
        assertTrue(CameraStyle.shaped(MODULE, true).ease() < MODULE.ease() && shaped.ease() >= MODULE.ease());
        assertEquals(0, shaped.overshootChance(), 0);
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
        assertEquals(learned.bendP50(), shaped.curve(), 1e-6f);
        assertEquals(TurnShape.DEFAULT_CURVE_PEAK, shaped.curvePeak(), 1e-6f);
        assertEquals(learned.overshootChance(), shaped.overshootChance(), 1e-6f);
        assertEquals(learned.overshootP50(), shaped.overshootDeg(), 1e-6f);
        assertEquals(learned.overshootMin(), shaped.overshootMin(), 1e-6f);
        assertTrue(shaped.ease() >= CameraStyle.MIN_EASE && shaped.ease() <= CameraStyle.MAX_EASE);
    }
}
