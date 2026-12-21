package dev.erebus.client.input;

import java.util.random.RandomGenerator;

/**
 * One turn as a hand makes it: slower out of rest, uneven effort, a bow that comes back across the line, a sway, a
 * brief hesitation, and a frame-to-frame tremor. {@link MouseSim} asks for one at the start of every turn from rest,
 * advances it once per frame, and uses it to scale the step and, when the profile sets a curve, to bend the path
 * ({@link TurnStep}). The top speed and the arrival rule hold, but the turn takes longer than the profile's plain law.
 *
 * <p>What this adds to the profile's clean curve, all drawn once per turn so no two turns are the same:
 * <ul>
 *   <li><b>Getting going:</b> a turn from rest ramps up over {@link #MIN_RISE} to {@link #MAX_RISE} seconds instead of
 *   leaving on the first frame at full speed.</li>
 *   <li><b>Effort:</b> the peak is {@link #MIN_PEAK} to 1 of the cap, the braking ease is {@link #MIN_EASE} to
 *   {@link #MAX_EASE} of the profile's, two slow waves (amplitudes drawn up to {@link #SLOW_WAVE} and
 *   {@link #FAST_WAVE}) move the speed along, a short zero-mean pulse varies each frame's pace a little more
 *   ({@link #advance}), and one brief hesitation ({@link #hesitation}) dips the pace for a few tens of milliseconds
 *   partway through the turn.</li>
 *   <li><b>The path:</b> the bow is {@link #MIN_BOW} to {@link #MAX_BOW} of the profile's curve, a late counter-bend
 *   of {@link #MIN_COUNTER} to {@link #MAX_COUNTER} of it turns the other way so the path comes back across the
 *   straight line, a slow sway with a faster second harmonic wavers the direction, a per-turn yaw/pitch asymmetry
 *   ({@link #warp}) tilts the path a little, and a short sideways tremor ({@link #advance}) keeps every frame from
 *   sitting on one clean curve.</li>
 * </ul>
 *
 * <p>The speed multiplier is never above 1, so the profile's top speed is never passed; the sideways slope from the
 * bow, counter-bend, sway and tremor is zero at both ends of the turn and stays within {@link #MAX_BEND} (a non-zero
 * curve can still lean the last approach a little through {@link #warp}); and a curve of zero stays an exact straight
 * line. Both noise states are clipped at {@link #NOISE_CUTOFF} spreads every
 * step, so the pulse subtracts at most 10% of the pace and the tremor adds at most 24% of the main bow at the clip.
 * The speed layer is kept light (a high drawn peak, small waves, a small pulse and one short hesitation) so a
 * hand-shaped turn keeps the module's own pace instead of making Crystal Aura's crystals feel slower; most of the
 * hand's look comes from the bow, sway, tremor, warp and braking ease. A caller that knows the player's own mouse is
 * moving passes a lower {@code noiseScale} (see
 * {@link SteerBlend}) so the synthetic noise layers quiet down while the player's hand is already on the mouse.
 * In simulation a hand-shaped turn with the tremor turned on reaches 4° within two ticks of the plain profile law at
 * worst. Two ticks is all the time a rescue or a flick has, so those turns are {@link MouseSim.Profile#promptly()
 * prompt}: they take only the path from here, not {@link #speed(double, double)} or {@link #ease}. Pure,
 * so every bound and the shape can be tested without a client.
 */
final class HandTurn {
    /** Seconds a turn from rest takes to reach full effort: a hand does not leave at top speed. */
    static final double MIN_RISE = 0.032;
    static final double MAX_RISE = 0.055;
    /** The turn's peak speed, as a share of the profile's top speed: close to the cap so turns keep their pace. */
    static final double MIN_PEAK = 0.95;
    /** The braking ease as a share of the profile's own: slower and quicker corrections both happen. */
    static final double MIN_EASE = 0.94;
    static final double MAX_EASE = 1.06;
    /** The main bow, as a share of the profile's curve. */
    static final double MIN_BOW = 0.65;
    static final double MAX_BOW = 1.50;
    /** The late counter-bend as a share of the main bow, and where it peaks in the turn. */
    static final double MIN_COUNTER = 0.30;
    static final double MAX_COUNTER = 0.58;
    static final double MIN_COUNTER_PEAK = 0.66;
    static final double MAX_COUNTER_PEAK = 0.82;
    /** The sway as a share of the main bow, its frequency band in hertz, and the faster second harmonic's shares. */
    static final double MIN_SWAY = 0.15;
    static final double MAX_SWAY = 0.30;
    static final double MIN_SWAY_HZ = 2.0;
    static final double MAX_SWAY_HZ = 4.8;
    static final double MIN_SWAY2 = 0.30;
    static final double MAX_SWAY2 = 0.55;
    static final double MIN_SWAY2_MULT = 1.5;
    static final double MAX_SWAY2_MULT = 2.3;
    /** How hard the sideways slope may lean at most (about 40 degrees off the line to the target). */
    static final double MAX_BEND = 0.85;
    /** Speed waves: the most each contributes, and the frequency bands of the slow and quick parts, in hertz. */
    static final double SLOW_WAVE = 0.045;
    static final double FAST_WAVE = 0.025;
    static final double MIN_WAVE_HZ = 1.4;
    static final double MAX_WAVE_HZ = 3.6;
    static final double MIN_FAST_HZ = 4.5;
    static final double MAX_FAST_HZ = 9.0;
    /** Per-frame hand noise: its time-constant draw range, its share of the pace and path, and its draw cutoff. */
    static final double MIN_NOISE_TAU = 0.014;
    static final double MAX_NOISE_TAU = 0.028;
    static final double PULSE_WEIGHT = 0.05;
    static final double TREMOR_WEIGHT = 0.12;
    static final double NOISE_CUTOFF = 2.0;
    /** One brief mid-turn hesitation: how deep, when it can sit, and how long it lasts (seconds). */
    static final double MIN_HESITATION_DEPTH = 0.04;
    static final double MAX_HESITATION_DEPTH = 0.09;
    static final double MIN_HESITATION_AT = 0.045;
    static final double MAX_HESITATION_AT = 0.220;
    static final double MIN_HESITATION_SPAN = 0.012;
    static final double MAX_HESITATION_SPAN = 0.030;
    /** The yaw/pitch asymmetry: how far a diagonal turn may lean, as a share of each axis's step. */
    static final double MAX_AXIS_GAIN = 0.08;

    private static final double TAU = Math.PI * 2;

    private final double curve;
    private final float curvePeak;
    private final float sign;
    private final double rise, peak, ease, bow, counter, counterPeak, sway, swayHz, swayPhase;
    private final double slowAmp, slowHz, slowPhase, fastAmp, fastHz, fastPhase;
    private final double pumpTau, tremorTau;
    private final double sway2, sway2Hz, sway2Phase;
    private final double hesitationAt, hesitationSpan, hesitationDepth;
    private final double yawGain, pitchGain;
    /** Clip of the two per-frame noise processes, each with spread about 1 and mean 0. */
    private double pulse, tremor;

    private HandTurn(double curve, float curvePeak, RandomGenerator rng) {
        this.curve = curve;
        this.curvePeak = curvePeak;
        sign = rng.nextBoolean() ? 1f : -1f;
        rise = between(rng, MIN_RISE, MAX_RISE);
        peak = between(rng, MIN_PEAK, 1);
        ease = between(rng, MIN_EASE, MAX_EASE);
        bow = between(rng, MIN_BOW, MAX_BOW);
        counter = between(rng, MIN_COUNTER, MAX_COUNTER);
        counterPeak = between(rng, MIN_COUNTER_PEAK, MAX_COUNTER_PEAK);
        sway = between(rng, MIN_SWAY, MAX_SWAY);
        swayHz = between(rng, MIN_SWAY_HZ, MAX_SWAY_HZ);
        swayPhase = rng.nextDouble() * TAU;
        slowHz = between(rng, MIN_WAVE_HZ, MAX_WAVE_HZ);
        slowPhase = rng.nextDouble() * TAU;
        fastHz = between(rng, MIN_FAST_HZ, MAX_FAST_HZ);
        fastPhase = rng.nextDouble() * TAU;
        // the waves vary from turn to turn but never dip deeper than the previous fixed amplitudes did
        slowAmp = between(rng, SLOW_WAVE * 0.65, SLOW_WAVE);
        fastAmp = between(rng, FAST_WAVE * 0.60, FAST_WAVE);
        pumpTau = between(rng, MIN_NOISE_TAU, MAX_NOISE_TAU);
        tremorTau = between(rng, MIN_NOISE_TAU, MAX_NOISE_TAU);
        sway2 = sway * between(rng, MIN_SWAY2, MAX_SWAY2);
        sway2Hz = swayHz * between(rng, MIN_SWAY2_MULT, MAX_SWAY2_MULT);
        sway2Phase = rng.nextDouble() * TAU;
        hesitationAt = between(rng, MIN_HESITATION_AT, MAX_HESITATION_AT);
        hesitationSpan = between(rng, MIN_HESITATION_SPAN, MAX_HESITATION_SPAN);
        hesitationDepth = between(rng, MIN_HESITATION_DEPTH, MAX_HESITATION_DEPTH);
        pitchGain = between(rng, -MAX_AXIS_GAIN, MAX_AXIS_GAIN);
        yawGain = -pitchGain;
    }

    /** A hand for one turn: the profile's curve and bend peak, and fresh draws for everything a hand varies. */
    static HandTurn rest(double curve, float curvePeak, RandomGenerator rng) {
        return new HandTurn(curve, curvePeak, rng);
    }

    /** Copies a drawn hand onto a different profile shape, keeping its noise state and every other draw. */
    private HandTurn(HandTurn from, double curve, float curvePeak) {
        this.curve = curve;
        this.curvePeak = curvePeak;
        sign = from.sign;
        rise = from.rise;
        peak = from.peak;
        ease = from.ease;
        bow = from.bow;
        counter = from.counter;
        counterPeak = from.counterPeak;
        sway = from.sway;
        swayHz = from.swayHz;
        swayPhase = from.swayPhase;
        slowAmp = from.slowAmp;
        slowHz = from.slowHz;
        slowPhase = from.slowPhase;
        fastAmp = from.fastAmp;
        fastHz = from.fastHz;
        fastPhase = from.fastPhase;
        pumpTau = from.pumpTau;
        tremorTau = from.tremorTau;
        sway2 = from.sway2;
        sway2Hz = from.sway2Hz;
        sway2Phase = from.sway2Phase;
        hesitationAt = from.hesitationAt;
        hesitationSpan = from.hesitationSpan;
        hesitationDepth = from.hesitationDepth;
        yawGain = from.yawGain;
        pitchGain = from.pitchGain;
        pulse = from.pulse;
        tremor = from.tremor;
    }

    /**
     * The same drawn hand on a new turn's profile: only the curve and bend peak change. Noise state and every other
     * draw carry over, so a turn that resumes under another module's profile never bows past that profile's own curve,
     * and a straight (zero-curve) return stays exactly straight.
     */
    HandTurn withShape(double curve, float curvePeak) {
        return new HandTurn(this, curve, curvePeak);
    }

    /**
     * Moves the frame-to-frame hand state on by {@code dt} seconds. Called once per frame by MouseSim before the step
     * and bend of the same frame: two short zero-mean processes give the pace a small change every frame and the path
     * a sideways tremor. Each state is clipped at {@link #NOISE_CUTOFF} spreads every step, so one draw or a long
     * run of them cannot dominate the turn. Each process keeps its own time constant for this turn.
     */
    void advance(double dt, RandomGenerator rng) {
        if (dt <= 0) return;
        double a = Math.exp(-dt / pumpTau);
        pulse = clip(pulse * a + Math.sqrt(1 - a * a) * rng.nextGaussian());
        a = Math.exp(-dt / tremorTau);
        tremor = clip(tremor * a + Math.sqrt(1 - a * a) * rng.nextGaussian());
    }

    /**
     * This turn's braking ease: the profile's own, varied a little from turn to turn. The return from an overshoot
     * skips this draw, so a recorded correction keeps its full faster ease.
     */
    double ease(double base) {
        return base * ease;
    }

    /** Step multiplier at {@code elapsed} seconds into the turn: at most 1, and zero at the very start. */
    double speed(double elapsed) {
        return speed(elapsed, 1);
    }

    /**
     * Step multiplier at {@code elapsed} seconds into the turn: at most 1, and zero at the very start.
     * {@code noiseScale} (0..1) scales the synthetic noise layers only (the per-frame pulse here; sway and tremor
     * are in {@link #bend(double, double, double)}); the drawn hesitation stays, so a player's own movement calms the
     * hand without making the turn stop hesitating.
     */
    double speed(double elapsed, double noiseScale) {
        double n = clamp(noiseScale, 0, 1);
        double t = Math.max(0, elapsed);
        double ramp = smooth(Math.min(1, t / rise));
        double breath = 1 + slowAmp * Math.sin(TAU * slowHz * t + slowPhase)
                + fastAmp * Math.sin(TAU * fastHz * t + fastPhase)
                + PULSE_WEIGHT * pulse * n;
        return Math.min(1, ramp * peak * breath * hesitation(t));
    }

    /**
     * The brief mid-turn hesitation: 1 outside its window, and a smooth cosine dip down to
     * {@code 1 - depth} at its center. Only ever slows the turn.
     */
    double hesitation(double elapsed) {
        double x = (elapsed - hesitationAt) / hesitationSpan;
        if (Math.abs(x) >= 1) return 1;
        return 1 - hesitationDepth * 0.5 * (1 + Math.cos(Math.PI * x));
    }

    /**
     * Sideways slope at {@code progress} (0 at the start of the turn, 1 at the target) and {@code elapsed} seconds in.
     * Zero when the curve is zero or at either end. The main bow follows the profile's curve and peak, the counter-bend
     * turns the other way late in the turn, the sway wavers the direction in between, and the tremor roughens every
     * frame of the path. A zero curve returns before any of them, so it stays exactly straight.
     */
    double bend(double progress, double elapsed) {
        return bend(progress, elapsed, 1);
    }

    /**
     * Like {@link #bend(double, double)}, with {@code noiseScale} (0..1) scaling the sway and tremor (the synthetic
     * noise layers) while the main bow and counter-bend stay as drawn.
     */
    double bend(double progress, double elapsed, double noiseScale) {
        if (curve <= 0 || progress <= 0 || progress >= 1) return 0;
        double n = clamp(noiseScale, 0, 1);
        double main = TurnShape.bend(progress, curve * bow, sign, curvePeak);
        double back = TurnShape.bendAt(progress, curve * bow * counter, -sign, counterPeak);
        double swing = 4 * progress * (1 - progress);
        double swayNow = curve * bow * (sway * Math.sin(TAU * swayHz * elapsed + swayPhase)
                + sway2 * Math.sin(TAU * sway2Hz * elapsed + sway2Phase)) * n * swing;
        double tremorNow = curve * bow * TREMOR_WEIGHT * tremor * n * swing;
        return clamp(main + back + swayNow + tremorNow, -MAX_BEND, MAX_BEND);
    }

    /**
     * Yaw/pitch asymmetry for one step direction: scales yaw by {@code 1 + yawGain} and pitch by
     * {@code 1 + pitchGain}, then renormalises so the step length is unchanged. A zero-curve turn returns the
     * direction untouched, so a straight turn stays exactly straight. Unit vectors in give unit vectors out.
     */
    double[] warp(double vx, double vy) {
        if (curve <= 0) return new double[]{vx, vy};
        double wx = vx * (1 + yawGain), wy = vy * (1 + pitchGain);
        double len = Math.hypot(wx, wy);
        if (len < 1e-12) return new double[]{vx, vy};
        return new double[]{wx / len, wy / len};
    }

    private static double between(RandomGenerator rng, double min, double max) {
        return min + (max - min) * rng.nextDouble();
    }

    private static double clip(double z) {
        return clamp(z, -NOISE_CUTOFF, NOISE_CUTOFF);
    }

    private static double smooth(double u) {
        return u * u * (3 - 2 * u);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
