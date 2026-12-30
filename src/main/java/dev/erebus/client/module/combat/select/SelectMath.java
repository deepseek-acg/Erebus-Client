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

    /**
     * Whether a full hit sent now does nothing because their hurt window is still running when it arrives. A window
     * your own weaker hit opened takes a full one on top, and so does one from fire or a fall; one from your own full
     * hit, or from any other fighter ({@code byOpponent}), swallows it.
     *
     * @param ownTick the tick of your last hit on them that opened a window, or {@link #NO_HIT}
     * @param ownFull whether that one was a full hit
     */
    public static boolean wastedInWindow(int nowTick, int hurtDuration, int hurtTime, int ownTick, boolean ownFull,
                                         boolean byOpponent, int pingTicks, int slack) {
        boolean own = ownTick != NO_HIT;
        if (own && windowOnTheWay(nowTick, ownTick, hurtTime, pingTicks, slack)) return ownFull;
        if (!stillHurt(hurtTime, pingTicks)) return false;
        if (own && openedByHit(windowStart(nowTick, hurtDuration, hurtTime), ownTick, pingTicks, slack)) return ownFull;
        return byOpponent;
    }

    /** No earlier hit on them to compare with (for {@link #windowOf}). */
    public static final int NO_HIT = Integer.MIN_VALUE;

    /**
     * The tick the hurt window a hit sent now lands in counts from. A hit that reaches the server while a window is
     * still running there opens no window of its own: inside one, {@code LivingEntity.hurtServer} only raises
     * {@code lastHurt} (MC LivingEntity.java:1199-1205) and sends no damage event, so the client's hurt time keeps
     * counting down from the window already running. Such a hit belongs to that window: {@code ownTick} when your
     * earlier hit opened it (or its window is still on its way to you), otherwise the tick that window started. A hit
     * that arrives after the window is over opens a new one at {@code nowTick}.
     *
     * @param ownTick the tick of your last hit on them, or {@link #NO_HIT}
     */
    public static int windowOf(int nowTick, int hurtDuration, int hurtTime, int ownTick, int pingTicks, int slack) {
        boolean own = ownTick != NO_HIT;
        if (stillHurt(hurtTime, pingTicks)) { // still running on the server when this click gets there
            int start = windowStart(nowTick, hurtDuration, hurtTime);
            return own && openedByHit(start, ownTick, pingTicks, slack) ? ownTick : start;
        }
        if (own && windowOnTheWay(nowTick, ownTick, hurtTime, pingTicks, slack)) return ownTick;
        return nowTick;
    }

    /** Whether a hold that started at {@code since} has run for its cap. */
    public static boolean heldLongEnough(long since, long now, long cap) {
        return now - since >= cap;
    }
}
