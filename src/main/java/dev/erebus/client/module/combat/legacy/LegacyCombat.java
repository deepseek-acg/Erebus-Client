package dev.erebus.client.module.combat.legacy;

/**
 * Rules of the legacy side its modules share, kept pure so they can be tested: whether pot PvP keeps going under attack,
 * and the round trip in ticks. When a hit counts again is {@link HitClock}'s.
 */
public final class LegacyCombat {
    private LegacyCombat() {
    }

    /** Whether pot PvP keeps going while a player attacks you: true on the legacy side, false on the modern one. */
    public static boolean potsUnderPressure(boolean legacy) {
        return legacy;
    }

    /**
     * The round trip in whole ticks, rounded down, and 0 when nothing is measured ({@code rttMs < 0}). Rounded down as a
     * click that waits for the end of a hurt window by it may be a tick late but not early: an early one does nothing.
     */
    public static int pingTicks(double rttMs) {
        return rttMs < 0 ? 0 : (int) Math.floor(rttMs / 50.0 + 1e-9);
    }
}
