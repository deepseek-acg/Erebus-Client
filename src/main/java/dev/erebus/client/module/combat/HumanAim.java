package dev.erebus.client.module.combat;

import java.util.random.RandomGenerator;

/**
 * The less regular side of human aim, as pure state: a hand that drifts on its posture and focus and now and then makes
 * a small correction, instead of adding even Gaussian wobble every frame.
 *
 * <p>Both outputs are normalized to a standard deviation of about 1, so the caller's Spread settings keep their
 * meaning. Speed noise has a mean of zero: it varies the pull speed around its value and never adds a pause. Point
 * noise is a slow drift around zero with quick, short corrections back toward the middle. A slow focus state changes
 * how strong the variation is over a few seconds at a time, without a steady push either way.
 *
 * <p>Pure: no game state or Minecraft classes, so the shape and statistics are unit-testable.
 */
final class HumanAim {
    /** Time constant of the slow focus state, in seconds. */
    private static final double FOCUS_SECONDS = 12.0;

    // point drift: slow posture sway, everyday hand wander, and brief corrective twitches
    private static final double P_SLOW_WEIGHT = 0.80;
    private static final double P_MID_WEIGHT = 0.45;
    private static final double P_JUMP_WEIGHT = 0.75;
    // speed variation: slow focus/arousal, everyday effort, and short bursts near the 2 Hz correction rhythm
    private static final double S_MOOD_WEIGHT = 0.58;
    private static final double S_EFFORT_WEIGHT = 0.48;
    private static final double S_BURST_WEIGHT = 0.65;

    // point state
    private double slowX, slowY, midX, midY, jumpX, jumpY;
    private double nextJump = 0.7;
    // speed state
    private double mood, effort, burst;
    private double nextBurst = 0.25;
    // slow focus state, shared by both
    private double focusNoise;

    // cached per Smoothness setting: the time constants and normalization only change when the setting changes
    private double pointSmooth = -1, pointSlowTau, pointMidTau, pointJumpTau, pointJumpInterval, pointNorm = 1;
    private double speedSmooth = -1, speedMoodTau, speedBurstTau, speedBurstInterval, speedNorm = 1;

    /** Advances the state by {@code dt} seconds. {@code speedSmooth} and {@code pointSmooth} are in seconds. */
    void step(double dt, double speedSmooth, double pointSmooth, RandomGenerator rng) {
        if (dt <= 0) return;
        double ps = Math.max(pointSmooth, 0.001);
        if (ps != this.pointSmooth) cachePoint(ps);
        double ss = Math.max(speedSmooth, 0.001);
        if (ss != this.speedSmooth) cacheSpeed(ss);
        focusNoise = ou(focusNoise, dt, FOCUS_SECONDS, rng);
        stepPoint(dt, rng);
        stepSpeed(dt, rng);
    }

    /** Speed variation around the pull's value: mean 0, spread about 1. */
    double speed() {
        return focus() * speedNorm * (S_MOOD_WEIGHT * mood + S_EFFORT_WEIGHT * effort + S_BURST_WEIGHT * burst);
    }

    /** Sideways aim-point drift: mean 0, spread about 1. */
    double pointX() {
        return focus() * pointNorm * (P_SLOW_WEIGHT * slowX + P_MID_WEIGHT * midX + P_JUMP_WEIGHT * jumpX);
    }

    /** Vertical aim-point drift: mean 0, spread about 1. */
    double pointY() {
        return focus() * pointNorm * (P_SLOW_WEIGHT * slowY + P_MID_WEIGHT * midY + P_JUMP_WEIGHT * jumpY);
    }

    private void cachePoint(double smooth) {
        pointSmooth = smooth;
        pointSlowTau = smooth * 2.4;
        pointMidTau = Math.max(0.035, smooth * 0.28);
        pointJumpTau = clamp(smooth * 0.16, 0.03, 0.25);
        pointJumpInterval = clamp(smooth * 2.4, 0.35, 2.4);
        // a short pulse adds variance rate * tau / 2; normalize so Spread keeps meaning the same amount of movement
        double variance = P_SLOW_WEIGHT * P_SLOW_WEIGHT + P_MID_WEIGHT * P_MID_WEIGHT
                + (pointJumpTau / pointJumpInterval) * P_JUMP_WEIGHT * P_JUMP_WEIGHT * 0.5;
        pointNorm = 1 / Math.sqrt(variance);
    }

    private void cacheSpeed(double smooth) {
        speedSmooth = smooth;
        speedMoodTau = smooth * 3.0;
        speedBurstTau = clamp(smooth * 0.45, 0.025, 0.4);
        speedBurstInterval = clamp(smooth * 2.8, 0.15, 5.0);
        double variance = S_MOOD_WEIGHT * S_MOOD_WEIGHT + S_EFFORT_WEIGHT * S_EFFORT_WEIGHT
                + (speedBurstTau / speedBurstInterval) * S_BURST_WEIGHT * S_BURST_WEIGHT * 0.5;
        speedNorm = 1 / Math.sqrt(variance);
    }

    private void stepPoint(double dt, RandomGenerator rng) {
        // each two-axis drift shares one decay draw, saving an exp per pair
        double a = Math.exp(-dt / pointSlowTau), k = Math.sqrt(1 - a * a);
        slowX = slowX * a + k * rng.nextGaussian();
        slowY = slowY * a + k * rng.nextGaussian();
        a = Math.exp(-dt / pointMidTau);
        k = Math.sqrt(1 - a * a);
        midX = midX * a + k * rng.nextGaussian();
        midY = midY * a + k * rng.nextGaussian();
        double decay = Math.exp(-dt / pointJumpTau);
        jumpX *= decay;
        jumpY *= decay;
        nextJump -= dt;
        while (nextJump <= 0) {
            double driftX = P_SLOW_WEIGHT * slowX + P_MID_WEIGHT * midX;
            double driftY = P_SLOW_WEIGHT * slowY + P_MID_WEIGHT * midY;
            // a quick correction mostly back toward the middle, with a little random aim noise of its own
            jumpX += -0.65 * driftX + 0.55 * rng.nextGaussian();
            jumpY += -0.65 * driftY + 0.55 * rng.nextGaussian();
            nextJump += pointJumpInterval * (0.6 + 0.8 * rng.nextDouble());
        }
    }

    private void stepSpeed(double dt, RandomGenerator rng) {
        mood = ou(mood, dt, speedMoodTau, rng);
        effort = ou(effort, dt, speedSmooth, rng);
        double decay = Math.exp(-dt / speedBurstTau);
        burst *= decay;
        nextBurst -= dt;
        while (nextBurst <= 0) {
            // one short shove of effort: its random sign speeds the pull up or slows it down equally
            burst += rng.nextGaussian();
            nextBurst += speedBurstInterval * (0.65 + 0.7 * rng.nextDouble());
        }
    }

    /** Slow focus changes the size of the variation by up to 18%, always around 1. */
    private double focus() {
        return 1 + 0.18 * Math.tanh(focusNoise);
    }

    /** One step of an Ornstein-Uhlenbeck process with stationary spread 1 and time constant {@code tau} seconds. */
    private static double ou(double x, double dt, double tau, RandomGenerator rng) {
        double a = Math.exp(-dt / tau);
        return x * a + Math.sqrt(1 - a * a) * rng.nextGaussian();
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
