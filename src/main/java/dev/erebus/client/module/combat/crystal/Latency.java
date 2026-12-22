package dev.erebus.client.module.combat.crystal;

/**
 * Click → visible answer delay, measured in client ticks from our own clicks (a crystal place to its spawn, an attack to
 * the crystal's removal, an obsidian click to the server's block update). The tab-list ping is coarse (a keep-alive every
 * 15 s, smoothed), so it is the seed until real samples exist. Afterwards it only stretches {@link #timeout} while it
 * reads higher than the samples, so a sudden ping rise doesn't look like a refusal. The estimate itself stays with the
 * samples: predictions and hurt times are reckoned from it, and one lag spike keeps the tab-list ping high for about a
 * minute.
 */
public final class Latency {
    private static final int SEED_SAMPLES = 3;

    // the tab-ping seed and the measured estimate are kept apart: the seed is re-read every tick, and must not overwrite
    // the first few samples while they build up
    private double seedAnswer = 2;
    private double seedDev = 1;
    private double answer;
    private double dev;
    private int samples;
    private double tpsFactor = 1;
    /** A tab-list ping has been supplied since the last reset, so the live ping may stretch the timeout. */
    private boolean pingSeen;

    /** Back to an unseeded default (2 ticks). */
    public void reset() {
        seedAnswer = 2;
        seedDev = 1;
        answer = 0;
        dev = 0;
        samples = 0;
        tpsFactor = 1;
        pingSeen = false;
    }

    /**
     * Our tab-list ping (ms). It is the estimate ({@code answer = ms/50 + 1}, {@code dev = answer/2}) until 3 samples
     * exist, and afterwards it stretches {@link #timeout} while it is higher, at once instead of after the many clicks
     * the smoothed samples need to catch up.
     */
    public void seedPing(int ms) {
        if (ms < 0) return;
        seedAnswer = Math.max(1, ms / 50.0 + 1);
        seedDev = seedAnswer / 2;
        pingSeen = true;
    }

    /**
     * One measured delay in client ticks; ignored unless {@code 1 ≤ ticks ≤ 100}. Jacobson/Karels smoothing:
     * {@code answer ← 7/8·a + 1/8·s}, {@code dev ← 3/4·dev + 1/4·|s − a|}. The measured estimate starts from the first
     * sample, and takes over from the seed at the third.
     */
    public void sample(int ticks) {
        if (ticks < 1 || ticks > 100) return;
        if (samples == 0) {
            answer = ticks;
            dev = ticks / 2.0;
        } else {
            double err = ticks - answer;
            answer += err / 8;
            dev = dev * 3 / 4 + Math.abs(err) / 4;
        }
        samples++;
    }

    /** Smoothed ticks from a click to the server's visible answer, at least 1 (the seed's until 3 samples exist). */
    public double answer() {
        return Math.max(1, samples < SEED_SAMPLES ? seedAnswer : answer);
    }

    /** Smoothed mean deviation (the seed's until 3 samples exist). */
    public double dev() {
        return samples < SEED_SAMPLES ? seedDev : dev;
    }

    /** Real samples taken so far. */
    public int samples() {
        return samples;
    }

    /** Round trip for server-time arithmetic: {@code max(0, answer − 0.5)} (0.5 is the mean server queueing). */
    public double rtt() {
        return Math.max(0, answer() - 0.5);
    }

    /** One way, {@code rtt/2}. */
    public double up() {
        return rtt() / 2;
    }

    /**
     * {@code clamp(ceil(answer + 4·dev) + 2, 3, 40) × tpsFactor}, rounded up (a deviation that has decayed to a hair
     * doesn't add a tick). While the live tab-list ping reads higher than the samples, its answer and deviation count
     * here: waiting too long for a lost answer costs less than taking a late one for a refusal.
     */
    public int timeout() {
        boolean pingHigher = pingSeen && seedAnswer > answer();
        double wait = pingHigher ? seedAnswer + 4 * seedDev : answer() + 4 * dev();
        int base = Math.max(3, Math.min(40, (int) Math.ceil(wait - 1e-3) + 2));
        return (int) Math.ceil(base * tpsFactor);
    }

    /** How much slower than 20 TPS the server runs, clamped 1..3; it stretches {@link #timeout}. */
    public void tpsFactor(double f) {
        tpsFactor = Double.isNaN(f) ? 1 : Math.max(1, Math.min(3, f));
    }

    /** The current TPS factor. */
    public double tpsFactor() {
        return tpsFactor;
    }
}
