package dev.erebus.client.input;

import com.google.gson.JsonObject;
import dev.erebus.client.ClientSettings;
import dev.erebus.client.Erebus;

import java.util.List;
import java.util.Optional;

/**
 * The camera style: the shape of the player's own turns, learned from a recording of their mouse and applied to every
 * turn that runs through {@link MouseSim#aim}.
 *
 * <p>The recording itself is never kept. {@link #learn} turns the frames into a {@link CameraProfile} and the frames are
 * dropped, so what is on disk is a few hundred bytes of distributions in {@code config/erebus/camera.json}, and
 * {@link #forget} removes it. Only mouse movement is read: no names, chat, coordinates, server address or target.
 *
 * <p>The one seam is {@link #shaped(MouseSim.Profile)}: {@link MouseSim#aim} runs every module's turn through it, so a
 * module never has to know a style exists. The module's own two speed ends are kept exactly; the shape between them
 * (ease, bend strength, where the bend turns hardest, overshoot, correction pace) comes from the recording. The
 * bend's strength and point are kept inside the same safe bounds as {@link TurnShape}, and a recorded correction can
 * only speed the return from an overshoot, never slow it.
 */
public final class CameraStyle {
    /** The snappiest and the gentlest ease a recording may ask for: the turn model stays the module's. */
    static final float MIN_EASE = 8f;
    static final float MAX_EASE = 32f;
    /** A recorded bow or overshoot past these is a wild number, not a style. */
    static final float MAX_CURVE = 0.5f;
    static final float MAX_OVERSHOOT_DEG = 8f;
    /** Past this a record's short correction is a snap, not a hand. */
    static final float MAX_CORRECTION_EASE = 80f;

    /** What was learned, or null when nothing has been recorded. */
    private static CameraProfile learned;

    private CameraStyle() {
    }

    /** The learned style, or null when nothing has been recorded. */
    public static CameraProfile profile() {
        return learned;
    }

    /** Whether a recorded style is both present and switched on for the modules to use. */
    public static boolean enabled() {
        if (learned == null) return false;
        ClientSettings client = Erebus.client();
        return client != null && client.cameraStyle.is("Recorded");
    }

    /**
     * Builds a style from a recording and keeps it. Empty when there was too little of the player's own movement to
     * describe a style, in which case the style that was already there is left alone.
     */
    public static Optional<CameraProfile> learn(List<CameraSample> frames) {
        Optional<CameraProfile> built = CameraProfile.learn(frames);
        built.ifPresent(p -> learned = p);
        return built;
    }

    /**
     * The profile a turn actually runs with: the module's own, reshaped to the recorded style when that style is on.
     * The two ends of the module's speed range are kept exactly, so a recording can never make a module slower or
     * faster than it was set to; only the path between those ends changes. A {@link MouseSim.Profile#promptly() prompt}
     * turn has a deadline worked out from its own ease, so of the style it takes only what costs no time: the bow, and
     * an ease quicker than its own, but no overshoot to come back from. A {@link MouseSim.Profile#flowing() flowing}
     * turn keeps its own ease too, unless the recorded one is quicker.
     */
    public static MouseSim.Profile shaped(MouseSim.Profile p) {
        return shaped(p, enabled());
    }

    /** The mapping on its own, so it can be tested without a client. */
    static MouseSim.Profile shaped(MouseSim.Profile p, boolean on) {
        CameraProfile style = learned;
        if (p == null || !on || style == null) return p;
        // time to the peak of a flick, as the exponential ease rate the turn model uses: a hand that is up to speed
        // sooner closes the gap sooner. Clamped to the eases the modules already use, so a wild recording cannot turn a
        // turn into a snap.
        float ease = (float) clamp(0.9 / (Math.max(style.riseMs(), 1) / 1000.0 + 0.01), MIN_EASE, MAX_EASE);
        // a flowing turn has its slow start from the hand's own speed (HandGlide): easing it out slower as well made it
        // crawl at one flat speed to its end
        if (p.prompt() || p.flow()) ease = Math.max(ease, p.ease());
        // how strongly it bends is read off how wide the recorded arc is (a clean arc that wide has a slope of pi times
        // it). The strongest single frame is mostly the hand's shake, which made nearly every recording bend at the cap
        float bend = (float) clamp(Math.min(style.bendP50(), Math.PI * style.curveP50()), 0, MAX_CURVE);
        float peak = bend > 0
                ? (float) clamp(style.bendAtP50(), TurnShape.MIN_CURVE_PEAK, TurnShape.MAX_CURVE_PEAK)
                : TurnShape.DEFAULT_CURVE_PEAK;
        return new MouseSim.Profile(p.maxSpeed(), p.minSpeed(), ease, bend,
                p.prompt() ? 0f : (float) clamp(style.overshootChance(), 0, 1),
                p.prompt() ? 0f : (float) clamp(style.overshootP50(), 0, MAX_OVERSHOOT_DEG),
                (float) clamp(style.overshootMin(), 0, 360), peak, correctionEase(ease, style, true),
                p.prompt(), p.flow());
    }

    /**
     * The ease for the return from an overshoot: the recorded correction's pace when that is quicker than the turn's
     * own ease, otherwise the turn's own ease. It is never slower than the module's ease, so using a recorded
     * correction cannot cost time.
     */
    public static float correctionEase(float mainEase) {
        return correctionEase(mainEase, learned, enabled());
    }

    /** The mapping on its own, so it can be tested without a client. */
    static float correctionEase(float mainEase, CameraProfile style, boolean on) {
        if (!on || style == null) return mainEase;
        double seconds = Math.max(style.correctionMs(), 1) / 1000.0;
        float recorded = (float) (0.9 / (seconds + 0.02));
        return (float) clamp(Math.max(mainEase, recorded), mainEase, MAX_CORRECTION_EASE);
    }

    /** The style as it goes into camera.json, or null when there is none. */
    public static JsonObject toJson() {
        return learned == null ? null : learned.toJson();
    }

    /** Reads a style back; a missing, malformed or older-version file leaves no style rather than a wrong one. */
    public static void load(JsonObject json) {
        learned = json == null ? null : CameraProfile.fromJson(json);
    }

    /** Forgets the style; camera.json is removed by the caller that saves. */
    public static void forget() {
        learned = null;
    }

    /** One line for the Client page: whether a recording is running, and what the last one described. */
    public static String status() {
        if (CameraRecorder.recording()) {
            int frames = CameraRecorder.size();
            return frames >= CameraRecorder.CAPACITY
                    ? "Recording: buffer full, keeping newest frames"
                    : "Recording: " + frames + " frames";
        }
        CameraProfile p = learned;
        if (p == null) return "No recording yet";
        return p.segments() + " mouse turns: " + p.flicks() + " flicks, " + p.tracking() + " tracking";
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
