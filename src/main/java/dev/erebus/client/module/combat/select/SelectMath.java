package dev.erebus.client.module.combat.select;

/**
 * The timing arithmetic behind Hit Select, kept apart from the game so it can be tested. A hurt window lasts about half
 * a second; the client sees one start about half a round trip after the server opened it, and a click sent now reaches
 * the server about half a round trip later. A hit meant to land as the window ends therefore has to go out a whole
 * ping before the window looks over locally.
 */
public final class SelectMath {
    private SelectMath() {
    }

    /** Hurt ticks to still hold for: the whole window, less your ping when it's counted, less Release early. */
    public static int allowance(int releaseEarly, int pingTicks, boolean countPing) {
        return releaseEarly + (countPing ? pingTicks : 0);
    }

    /** Whether their hurt window still looks too long for the round trip, so a hit now would be wasted. */
    public static boolean stillHurt(int hurtTime, int allowance) {
        return hurtTime > allowance;
    }

    /** The tick the client saw their hurt start: now, less how much of the window has already run out. */
    public static int windowStart(int nowTick, int hurtDuration, int hurtTime) {
        return nowTick - (hurtDuration - hurtTime);
    }

    /**
     * Whether a window that started at {@code windowStart} was opened by your hit at {@code hitTick}: it starts at that
     * tick or within a ping (plus {@code slack}) of it. One that began before your hit is from something else, and one
     * that begins later still isn't this hit's either.
     */
    public static boolean openedByHit(int windowStart, int hitTick, int pingTicks, int slack) {
        return windowStart >= hitTick && windowStart <= hitTick + pingTicks + slack;
    }

    /**
     * Whether your hit's window may not have shown up yet: they don't look hurt and it's still within a ping (plus
     * {@code slack}) of the hit.
     */
    public static boolean windowOnTheWay(int nowTick, int hitTick, int hurtTime, int pingTicks, int slack) {
        int since = nowTick - hitTick;
        return hurtTime == 0 && since >= 0 && since <= pingTicks + slack;
    }

    /** Whether a hold that started at {@code since} has run for its cap. */
    public static boolean heldLongEnough(long since, long now, long cap) {
        return now - since >= cap;
    }
}
