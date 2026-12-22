package dev.erebus.client.module.combat.legacy;

import dev.erebus.client.module.combat.select.SelectMath;

/**
 * The 1.8 rules shared by the legacy side's combat modules, kept pure so they can be tested: when a normal hit is
 * wasted in a hurt window, when a hit is worth a W tap, whether pot PvP keeps going under attack, and how the round
 * trip becomes the hurt window's edge. They differ from the modern side: a 1.8 hit has no charge, an ignored equal hit
 * does not reset the sprint, and pot PvP is fought while taking hits.
 */
public final class LegacyCombat {
    private LegacyCombat() {
    }

    /**
     * Whether a normal 1.8 hit should be held: you opened the window, it will still be running when the click arrives,
     * and the hit is not a stronger crit. A window opened by fire or someone else is not held: a full hit can be
     * stronger and land. A crit is stronger only when the strongest hit in the window was not also a crit.
     */
    public static boolean holdsNormalHit(boolean legacy, int hurtTime, int pingTicks, boolean crit,
                                         boolean ownWindow, boolean ownCrit) {
        return legacy && ownWindow && !(crit && !ownCrit)
                && SelectMath.stillHurt(hurtTime, SelectMath.allowance(0, pingTicks, true));
    }

    /**
     * Whether a 1.8 hit should tap W: a hit into a window you opened is ignored unless it is a stronger crit, so that
     * one is skipped; a window from fire or someone else is left alone, since the hit can land. A crit is stronger only
     * when the strongest hit in the window was not also a crit.
     */
    public static boolean tapsAfterHit(boolean legacy, int hurtTime, int pingTicks, boolean crit,
                                       boolean ownWindow, boolean ownCrit) {
        if (!legacy || !ownWindow) return true;
        return !SelectMath.stillHurt(hurtTime, SelectMath.allowance(0, pingTicks, true)) || crit && !ownCrit;
    }

    /** How long a hurt window lasts, in ticks: a hit no stronger than the one that opened it does nothing meanwhile. */
    public static final int WINDOW = 10;

    /**
     * Ticks until a click sent now would count against someone in a window you opened, from the hurt time you see: that
     * is late by the way here, and the click arrives late by the way there, so a round trip comes off it.
     */
    public static int ticksToOpen(int hurtTime, int pingTicks) {
        return Math.max(0, hurtTime - pingTicks);
    }

    /** The same while the answer to your hit is still on its way: counted from the hit, {@code sinceHit} ticks ago. */
    public static int ticksToOpenAfterHit(int sinceHit) {
        return Math.max(0, WINDOW - sinceHit);
    }

    /** Whether pot PvP keeps going while a player attacks you: true on the legacy side, false on the modern one. */
    public static boolean potsUnderPressure(boolean legacy) {
        return legacy;
    }

    /**
     * The round trip in whole ticks for the hurt window's edge, rounded down. A 1.8 window lasts ten ticks from the hit,
     * and the click has to leave a whole round trip before the window looks over on the client, so it arrives as the
     * window ends. Rounding up sends the click a tick early, and a click that arrives inside the window does nothing;
     * one that leaves a tick late still lands. The legacy side therefore uses the low end of the measured round trip
     * ({@link dev.erebus.client.util.Ping#lowMs()}) and never rounds it up. {@code rttMs < 0} (nothing measured, and the
     * tab list shows nothing) counts as no compensation at all, for the same reason: the click leaves at the last
     * visible tick and lands a little late, where a guessed round trip could send it early into the window.
     */
    public static int pingTicks(double rttMs) {
        return rttMs < 0 ? 0 : (int) Math.floor(rttMs / 50.0 + 1e-9);
    }
}
