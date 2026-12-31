package dev.erebus.client.module.combat.crystal;

/**
 * How long MouseSim takes to close a turn. {@code MouseSim.frameDelta} moves
 * {@code min(max(θ·(1 − e^(−ease·dt)), minSpeed·dt), maxSpeed·dt)} per frame, which for small frames is the
 * continuous law {@code dθ/dt = −clamp(ease·θ, minSpeed, maxSpeed)}: constant top speed far out, exponential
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
     * {@code angleDeg ≤ toleranceDeg}. The player's own mouse movement is not in it.
     */
    public static int ticks(double angleDeg, double toleranceDeg, double maxSpeed, double minSpeed, double ease) {
        if (!(angleDeg > toleranceDeg)) return 0;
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
        return (int) Math.ceil(t * 20 - 1e-9);
    }

    /**
     * The ease for a turn whose click is not due for {@code slack} ticks: it lands after a little more than half of
     * them, so it reads as one calm movement and still has time to spare. The turn's own {@code ease} when the click is
     * due sooner than that would take, and never slower than an easy flick of a person's.
     */
    public static float unhurriedEase(float ease, int slack) {
        if (slack <= 3) return ease;
        double seconds = slack / 20.0 * UNHURRIED;
        return (float) Math.max(Math.min(MIN_EASE, ease), Math.min(ease, LANDED / seconds));
    }

    /** Share of the time left that an unhurried turn takes, and the ease that is about 35° a quarter of a second. */
    private static final double UNHURRIED = 0.6;
    private static final double MIN_EASE = 10;
    /** An ease law is down to a few percent of its turn after this many time constants. */
    private static final double LANDED = 3.5;
}
