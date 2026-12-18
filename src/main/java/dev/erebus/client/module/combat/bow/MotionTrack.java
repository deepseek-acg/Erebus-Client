package dev.erebus.client.module.combat.bow;

import java.util.ArrayDeque;
import java.util.Iterator;

/** The last few ticks of one opponent's server-side motion, newest first, for guessing the keys they hold. */
public final class MotionTrack {
    private static final int CAPACITY = 60;
    /**
     * Gaps up to this many ticks are filled in by {@link #arrive}; a longer one means the opponent was out of sight,
     * and a straight line across it would read as keys they never pressed.
     */
    private static final int MAX_FILL = 10;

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

    /**
     * Records a position that arrived on {@code s.tick()}, filling the ticks since the newest sample in a straight
     * line. The server sends a player's position only every second tick, so without the fill the moves would read as
     * nothing, then double, and no keys could be inferred. The filled ticks take {@code s}'s flags. A sample not newer
     * than the newest is ignored; after a gap over {@link #MAX_FILL} ticks the history starts again from {@code s}.
     * Returns how many ticks were added.
     */
    public int arrive(Sample s) {
        if (samples.isEmpty()) {
            add(s);
            return 1;
        }
        Sample last = samples.peekFirst();
        int gap = s.tick() - last.tick();
        if (gap <= 0) return 0;
        if (gap > MAX_FILL) {
            samples.clear();
            add(s);
            return 1;
        }
        for (int i = 1; i <= gap; i++) {
            double f = (double) i / gap;
            add(new Sample(last.tick() + i, last.x() + (s.x() - last.x()) * f, last.y() + (s.y() - last.y()) * f,
                    last.z() + (s.z() - last.z()) * f, s.onGround(), s.yaw(), s.sprinting(), s.sneaking(),
                    s.hurtTime()));
        }
        return gap;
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
