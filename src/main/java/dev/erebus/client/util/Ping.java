package dev.erebus.client.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

/**
 * Your round trip to the server, measured from your own actions. Every use click, block place and dig carries a
 * prediction sequence number, and the server acknowledges it at the end of the tick it handled it in
 * ({@code ServerGamePacketListenerImpl.ackBlockChangesUpTo}, sent from its {@code tick}). The time from the click to
 * that answer is the round trip plus the wait for the server's tick: exactly how long an action of yours takes to be
 * in effect on the server and seen back. Nothing is sent for it; it only watches what the game sends anyway.
 *
 * <p>The tab-list ping is the fallback until the first sample. It is the server's own keep-alive measure, but it
 * is refreshed only every 30 seconds, reads 0 for the first of them, and many servers' tab plugins show 0 or a made-up
 * number: Auto Shield, trusting a 0, raised the shield 5 ticks late at a 330 ms round trip.
 */
public final class Ping {
    private static final Estimate EST = new Estimate();
    /** The same, timed from when the packet left rather than from the click. */
    private static final Estimate WIRE = new Estimate();
    private static final int RING = 64;
    private static final int[] seqs = new int[RING];
    private static final long[] sentAt = new long[RING];
    /** When its packet really went out, 0 while it waits (FakeLag, Blink) or is unknown. */
    private static final long[] leftAt = new long[RING];
    private static int head;

    private Ping() {
    }

    /** A prediction sequence the game has just started (its packet goes out now). */
    public static synchronized void sent(int seq) {
        int i = head++ % RING;
        seqs[i] = seq;
        leftAt[i] = 0;
        sentAt[i] = System.nanoTime();
    }

    /** The packet of this sequence goes out now. Packets that were held back leave on another thread. */
    public static synchronized void left(int seq) {
        for (int i = 0; i < RING; i++) if (sentAt[i] != 0 && seqs[i] == seq) leftAt[i] = System.nanoTime();
    }

    /**
     * The server has acknowledged every sequence up to {@code seq}. The newest one it covers is the sample: an older one
     * acknowledged in the same answer also waited for the newer.
     */
    public static synchronized void acked(int seq) {
        long now = System.nanoTime();
        long best = -1;
        long bestLeft = 0;
        int bestSeq = Integer.MIN_VALUE;
        for (int i = 0; i < RING; i++) {
            if (sentAt[i] == 0 || seqs[i] > seq) continue;
            if (seqs[i] > bestSeq) {
                bestSeq = seqs[i];
                best = sentAt[i];
                bestLeft = leftAt[i];
            }
            sentAt[i] = 0;
        }
        if (best < 0) return;
        EST.sample((now - best) / 1e6);
        if (bestLeft != 0) WIRE.sample((now - bestLeft) / 1e6);
    }

    /**
     * A new world (a join, a respawn into another dimension): its sequence numbers start over, so the ones still
     * waiting can't be matched to its answers. The estimate is kept; a new server's samples take over within a few.
     */
    public static synchronized void newSequences() {
        java.util.Arrays.fill(sentAt, 0);
    }

    /**
     * Whether there are measured samples. They don't go stale: a connection's round trip changes slowly, and the last
     * measure (even a minute old) is a better guess than a tab list that may not show it at all.
     */
    public static boolean measured() {
        return EST.samples() > 0;
    }

    /**
     * The round trip in milliseconds, with its usual spread on top: measured, or else the tab list's, or -1 for none.
     * A tab-list 0 counts as none: it is what the server shows for its first 30 seconds, and what many tab plugins show.
     */
    public static double ms() {
        if (measured()) return EST.high();
        return tabMs();
    }

    /**
     * {@link #ms()} without the spread: the round trip most samples come in over. Timing that must not act early (a
     * click into a hurt window does nothing) uses this end, not the high one.
     */
    public static double lowMs() {
        if (measured()) return EST.low();
        return tabMs();
    }

    /**
     * {@link #lowMs()} without the time packets of yours are held back here: what something sent right now takes. The
     * others count that time, so under FakeLag they show its delay on top.
     */
    public static double wireLowMs() {
        return WIRE.samples() > 0 ? WIRE.low() : tabMs();
    }

    /** {@link #ms()} in whole ticks, rounded up; {@code fallback} when nothing is known at all. */
    public static int ticks(int fallback) {
        double ms = ms();
        return ms < 0 ? fallback : (int) Math.ceil(ms / 50.0 - 1e-9);
    }

    private static int tabMs() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null || mc.player == null) return -1;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null || info.getLatency() <= 0 ? -1 : info.getLatency();
    }

    /**
     * Jacobson/Karels smoothing of the samples: {@code mean ← 7/8·mean + 1/8·s}, {@code dev ← 3/4·dev + 1/4·|s − mean|},
     * starting from the first sample. A spike counts for an eighth; a lasting change takes over in a few samples.
     */
    static final class Estimate {
        private double mean;
        private double dev;
        private int samples;

        void sample(double ms) {
            if (ms < 0 || ms > 5000) return;
            if (samples == 0) {
                mean = ms;
                dev = ms / 4;
            } else {
                double err = ms - mean;
                mean += err / 8;
                dev = dev * 3 / 4 + Math.abs(err) / 4;
            }
            samples++;
        }

        void reset() {
            mean = dev = 0;
            samples = 0;
        }

        int samples() {
            return samples;
        }

        double mean() {
            return mean;
        }

        /** The mean plus the spread: a round trip that most samples come in under. */
        double high() {
            return mean + dev;
        }

        /** The mean less the spread: a round trip that most samples come in over. */
        double low() {
            return Math.max(0, mean - dev);
        }
    }
}
