package dev.erebus.client.module.combat.bow;

import java.util.ArrayDeque;
import java.util.Iterator;

/** The last few ticks of one opponent's server-side motion, newest first, for guessing the keys they hold. */
public final class MotionTrack {
    private static final int CAPACITY = 60;

    /** What the server showed of the opponent on one tick; the position is their feet. */
    public record Sample(int tick, double x, double y, double z, boolean onGround, float yaw, boolean sprinting,
                         boolean sneaking, int hurtTime) {
    }

    private final ArrayDeque<Sample> samples = new ArrayDeque<>();

    /** Records a tick, forgetting the oldest beyond the last 60. */
    public void add(Sample s) {
        samples.addFirst(s);
        if (samples.size() > CAPACITY) samples.removeLast();
    }

    /** How many ticks are held. */
    public int size() {
        return samples.size();
    }

    /** The sample {@code back} ticks before the newest (0 = newest). */
    public Sample get(int back) {
        if (back < 0 || back >= samples.size()) throw new IndexOutOfBoundsException("back " + back);
        Iterator<Sample> it = samples.iterator();
        for (int i = 0; i < back; i++) it.next();
        return it.next();
    }
}
