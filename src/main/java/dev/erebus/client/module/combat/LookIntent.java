package dev.erebus.client.module.combat;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Which of several people the player means to hit, read from where they have been looking, with no game state so it
 * can be tested. The angle from the crosshair right now is a poor guess on its own: a fall swings the view, and the
 * one who happens to be nearest the crosshair on one tick is not always the one the player has been tracking. So
 * each candidate keeps a running average of their angle (an exponential average over roughly the last second), and
 * the score mixes that with the angle now, their distance, and whether a smash on them is actually coming.
 *
 * <p>Switching away from the current target takes a clear margin, so two people standing close together don't make
 * the aim flick between them from tick to tick.
 */
public final class LookIntent {
    /** How much of each new angle the average takes: about the last 6 ticks carry most of the weight. */
    public static final double ALPHA = 0.15;
    /** Ticks without a sighting before someone's average is dropped. */
    public static final int FORGET_TICKS = 40;
    /** The degrees a projected smash is worth: someone you can actually hit beats someone you merely face. */
    public static final double CONTACT_BONUS = 10;
    /** How much better (in score degrees) another candidate has to be before the aim leaves the current one. */
    public static final double SWITCH_MARGIN = 8;
    /** The degrees one block of distance costs. */
    public static final double PER_BLOCK = 0.1;

    private static final class Seen {
        double average;
        int lastTick;
    }

    private final Map<Integer, Seen> seen = new HashMap<>();

    /** Notes that the entity with this id was {@code angle} degrees from the crosshair on {@code tick}. */
    public void see(int id, double angle, int tick) {
        if (!Double.isFinite(angle)) return;
        Seen s = seen.get(id);
        if (s == null || tick - s.lastTick > FORGET_TICKS) {
            s = new Seen();
            s.average = angle; // a first sighting is its own average
            seen.put(id, s);
        } else if (tick != s.lastTick) {
            s.average += ALPHA * (angle - s.average);
        }
        s.lastTick = tick;
    }

    /** Their running average angle, or {@code now} when they have not been seen lately. */
    public double recent(int id, double now) {
        Seen s = seen.get(id);
        return s == null ? now : s.average;
    }

    /** Drops everyone not seen for {@link #FORGET_TICKS} ticks before {@code tick}. */
    public void forget(int tick) {
        for (Iterator<Seen> it = seen.values().iterator(); it.hasNext(); ) {
            if (tick - it.next().lastTick > FORGET_TICKS) it.remove();
        }
    }

    public void clear() {
        seen.clear();
    }

    public int size() {
        return seen.size();
    }

    /**
     * How strongly someone looks like the intended target: lower is better. Half the angle now and half the recent
     * average, a little for distance, and the {@link #CONTACT_BONUS} off when the fall can actually reach them.
     */
    public static double score(double angle, double recent, double distance, boolean contact) {
        return 0.5 * angle + 0.5 * recent + distance * PER_BLOCK - (contact ? CONTACT_BONUS : 0);
    }

    /** Whether a candidate scoring {@code candidate} should replace the current target scoring {@code current}. */
    public static boolean worthSwitching(double candidate, double current) {
        return candidate < current - SWITCH_MARGIN;
    }
}
