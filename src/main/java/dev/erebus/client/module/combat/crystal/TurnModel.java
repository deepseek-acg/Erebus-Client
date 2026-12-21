package dev.erebus.client.module.combat.crystal;

/**
 * How long MouseSim takes to close a turn. {@code MouseSim.frameDelta} moves
 * {@code min(max(θ·(1 − e^(−ease·dt)), minSpeed·dt), maxSpeed·dt)·pull} per frame, which for small frames is the
 * continuous law {@code dθ/dt = −pull·clamp(ease·θ, minSpeed, maxSpeed)}: constant top speed far out, exponential
 * easing in the middle, constant minimum speed at the end. This integrates it exactly.
 *
 * <p>The hand layer on top ({@code HandTurn}: a slower start, a varied peak and braking ease, and per-frame pace and
 * path noise) is not in this law. In simulation a Crystal Aura or Anchor Sequence turn reaches a 4° tolerance within
 * two ticks of this model at worst; Crystal Aura's turn budget has six ticks to spare for it, and Anchor Sequence
 * waits for the crosshair to settle, so only the spot score's tick estimate stays a little optimistic.
 */
public final class TurnModel {
    private TurnModel() {
    }

    /**
     * Client ticks ({@code ceil(seconds·20)}) from {@code angleDeg} down to {@code toleranceDeg}; 0 when
     * {@code angleDeg ≤ toleranceDeg}. {@code pull} is a fraction (a value above 1 is read as a percentage).
     */
    public static int ticks(double angleDeg, double toleranceDeg, double maxSpeed, double minSpeed, double ease, double pull) {
        if (!(angleDeg > toleranceDeg)) return 0;
        if (pull > 1) pull /= 100;
        pull = Math.max(0.01, Math.min(1, pull));
        maxSpeed = Math.max(1e-3, maxSpeed);
        minSpeed = Math.max(1e-3, Math.min(minSpeed, maxSpeed));
        ease = Math.max(1e-3, ease);
        double hi = maxSpeed / ease; // above this angle the turn runs at top speed
        double lo = minSpeed / ease; // below it, at the minimum speed
        double a = angleDeg, tol = Math.max(0, toleranceDeg), t = 0;
        if (a > hi) {
            double to = Math.max(hi, tol);
            t += (a - to) / maxSpeed;
            a = to;
        }
        if (a > tol && a > lo) {
            double to = Math.max(lo, tol);
            t += Math.log(a / to) / ease;
            a = to;
        }
        if (a > tol) t += (a - tol) / minSpeed;
        return (int) Math.ceil(t / pull * 20 - 1e-9);
    }
}
