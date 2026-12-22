package dev.erebus.client.module.combat.legacy;

/**
 * The hurt window your hits opened on one opponent, free of game state so it can be tested.
 *
 * <p>A 1.8 server ignores an equal hit for ten ticks after one that landed. Two clicks ten ticks apart also arrive ten
 * ticks apart, however long the way is, so the window is counted from the click that opened it and not from the hurt
 * animation, which is late by a round trip that can only be estimated. The animation is still what says whether the click
 * landed at all, and which one did when two went out before the answer.
 */
public final class HitClock {
    /** How long a hurt window lasts, in ticks: a hit no stronger than the one that opened it does nothing meanwhile. */
    public static final int WINDOW = 10;
    /** Ticks an answer may be later than expected before the hit counts as one that never landed. */
    static final int SLACK = 2;
    private static final int NONE = Integer.MIN_VALUE;

    /** The ticks of the hit that opened the window, and of the last one sent after it before the answer came. */
    private int opened = NONE, spare = NONE;
    private boolean crit, spareCrit;
    /** Whether the server's answer is in: they were seen to be hurt by it. */
    private boolean answered;

    /** Notes a hit going out at tick {@code now}; {@code expected} is how many ticks an answer usually takes. */
    public void hit(int now, boolean isCrit, double expected) {
        if (ticksToOpen(now, expected) == 0) {
            opened = now;
            crit = isCrit;
            spare = NONE;
            answered = false;
        } else if (answered) {
            crit |= isCrit; // a crit raises what the window lets through, but opens no new one
        } else {
            spare = now;
            spareCrit = isCrit;
        }
    }

    /**
     * Notes that they were seen getting hurt at tick {@code started}. Returns how many ticks the answer to your hit took,
     * or -1 when that can't be told: it isn't yours, or two hits could have been the one.
     */
    public int hurt(int started, double expected) {
        if (answered || opened == NONE || started <= opened) return -1;
        boolean two = spare != NONE && spare < started;
        int last = two ? spare : opened;
        if (started - last > expected + SLACK) return -1; // something else hurt them
        answered = true;
        if (!two) {
            crit |= spare != NONE && spareCrit;
            return started - opened;
        }
        // the first one that could be it, unless the later one fits what an answer takes at least as well: taking the
        // later one can only make the next click late, never early
        if (Math.abs(started - spare - expected) <= Math.abs(started - opened - expected)) {
            opened = spare;
            crit = spareCrit;
        } else {
            crit |= spareCrit;
        }
        return -1;
    }

    /** Ticks until a normal hit sent now counts; 0 also when no answer came, as the hit then opened nothing. */
    public int ticksToOpen(int now, double expected) {
        if (opened == NONE || now < opened || now - opened >= WINDOW) return 0;
        if (!answered && now - Math.max(opened, spare) > expected + SLACK) return 0;
        return WINDOW - (now - opened);
    }

    /** Whether the answer to your hit is still on its way. */
    public boolean unanswered(int now, double expected) {
        return !answered && ticksToOpen(now, expected) > 0;
    }

    /** Ticks since the hit that opened the window. */
    public int since(int now) {
        return opened == NONE || now < opened ? 1000 : now - opened;
    }

    /** Whether the strongest hit in the window was a crit. */
    public boolean crit() {
        return crit;
    }
}
