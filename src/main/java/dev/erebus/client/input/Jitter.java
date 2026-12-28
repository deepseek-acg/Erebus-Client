package dev.erebus.client.input;

import dev.erebus.client.ClientSettings;
import dev.erebus.client.Erebus;
import net.minecraft.client.Minecraft;

import java.util.ArrayDeque;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Sub-tick timing jitter shared by every module and macro: each time a module times something (a delay, a reaction, a
 * pause, how long a key stays down) the time it set is moved by a small Gaussian amount, finer than a game tick.
 *
 * <p>The game runs on 50 ms ticks, so most of what a module does reaches the server at a tick, and a fixed delay of
 * three ticks would land exactly three ticks later every time, which a person never does: their press happens somewhere
 * inside a tick and the game picks it up at the next one. Here the delay is taken as a moment in milliseconds, the
 * noise is added to it, and the tick that moment falls in is used: a 3-tick delay with 10 ms of noise is still three
 * ticks most of the time and sometimes two or four, in proportion to how far the noise reached, so on average it stays
 * exactly the delay that was set.
 *
 * <p>What a module does in an open inventory goes out the moment it happens rather than at a tick, so there the jitter
 * is real sub-tick timing: {@link #screen} holds the move or key press back by a small Gaussian amount and the frame
 * that reaches that moment does it (all of a tick's screen input in its order, and always before the next tick).
 *
 * <p>The amount is the Client page's Jitter spread (one standard deviation). The noise is cut off at two and a half
 * of them, so even the widest spread moves a time by at most a tick.
 */
public final class Jitter {
    /** One game tick, in milliseconds. */
    public static final double TICK_MS = 50;
    /** How many standard deviations the noise may reach. */
    static final double CUTOFF = 2.5;
    /** A screen input is never held back further than this, so it still happens before the next tick. */
    static final double SCREEN_MAX_MS = 40;

    private Jitter() {
    }

    /** Whether timing jitter is on. */
    public static boolean on() {
        ClientSettings c = Erebus.client();
        return c != null && c.timingJitter.get() && spreadMs() > 0;
    }

    /** The noise's standard deviation, in milliseconds. */
    public static double spreadMs() {
        ClientSettings c = Erebus.client();
        return c == null ? 0 : c.jitterSpread.get();
    }

    private static ThreadLocalRandom rnd() {
        return ThreadLocalRandom.current();
    }

    /** One draw of the noise in milliseconds (0 while jitter is off). */
    public static double noiseMs() {
        if (!on()) return 0;
        return clip(rnd().nextGaussian(), spreadMs());
    }

    /** A standard normal draw {@code z} as noise of standard deviation {@code sd}, cut off at {@link #CUTOFF}. */
    static double clip(double z, double sd) {
        return Math.max(-CUTOFF, Math.min(CUTOFF, z)) * sd;
    }

    // ---------------------------------------------------------------- tick-based times

    /**
     * A delay of {@code ticks} game ticks with the jitter: still {@code ticks} most of the time, one more or one less
     * now and then. 0 (or less) stays as it is: "the same tick" is a choice, not a time, and the noise can't make
     * something happen before it was decided. A delay of at least one tick stays at least one, so nothing that was set
     * for a later tick is pulled into the same one.
     */
    public static int ticks(int ticks) {
        if (ticks <= 0 || !on()) return ticks;
        return ticks(ticks, noiseMs(), rnd().nextDouble());
    }

    /** {@link #ticks(int)} for a delay that isn't a whole number of ticks; the result is whole ticks either way. */
    public static int ticks(double ticks) {
        if (ticks <= 0) return 0;
        if (!on()) return (int) Math.round(ticks);
        return ticks(ticks, noiseMs(), rnd().nextDouble());
    }

    /**
     * The tick a delay of {@code ticks} lands in once {@code noiseMs} is added: the moment is rounded to a whole tick at
     * random in proportion to its remainder ({@code u} uniform in [0, 1)), which is where a press made at a random
     * point inside a tick is picked up, and keeps the average at the moment itself. Never less than one tick for a
     * delay of one or more, and never negative.
     */
    static int ticks(double ticks, double noiseMs, double u) {
        if (ticks <= 0) return 0;
        double t = Math.max(0, ticks + noiseMs / TICK_MS);
        int whole = (int) Math.floor(t);
        int out = u < t - whole ? whole + 1 : whole;
        return ticks >= 1 ? Math.max(1, out) : out;
    }

    /**
     * A jittered time a module compares against for as long as one thing lasts (the ticks since a swap, since a crouch,
     * since a detonate click), checked every tick. It is rolled once per event and then held: rolled afresh each tick,
     * the noise would average itself away and the earliest draw would always win. A new event (another key, such as
     * the tick it began) or a changed setting rolls it again.
     */
    public static final class Held {
        private double base = Double.NaN;
        private long event = Long.MIN_VALUE;
        private double value;

        /** {@link Jitter#ticks(double)} of {@code base}, held while {@code event} stays the same. */
        public int ticks(double base, long event) {
            if (base != this.base || event != this.event) {
                this.base = base;
                this.event = event;
                value = Jitter.ticks(base);
            }
            return (int) value;
        }

        /** {@link Jitter#ms(double)} of {@code base}, held while {@code event} stays the same. */
        public double ms(double base, long event) {
            if (base != this.base || event != this.event) {
                this.base = base;
                this.event = event;
                value = Jitter.ms(base);
            }
            return value;
        }
    }

    // ---------------------------------------------------------------- millisecond times

    /** A time in milliseconds with the jitter; 0 (or less) stays as it is, and the result is never negative. */
    public static double ms(double ms) {
        if (ms <= 0) return ms;
        return Math.max(0, ms + noiseMs());
    }

    /** {@link #ms(double)}, rounded to whole milliseconds. */
    public static long ms(long ms) {
        if (ms <= 0) return ms;
        return Math.round(ms((double) ms));
    }

    /** A time in nanoseconds with the jitter (the same noise as {@link #ms}, for timers kept in nanoseconds). */
    public static long nanos(long nanos) {
        if (nanos <= 0) return nanos;
        return Math.max(0, nanos + Math.round(noiseMs() * 1_000_000));
    }

    // ---------------------------------------------------------------- sub-tick screen input

    /** One waiting piece of screen input, or (not {@code inScreen}) a step that must only come after it. */
    private record Pending(Runnable run, boolean inScreen) {
    }

    /** Screen input waiting for its moment, in order. */
    private static final ArrayDeque<Pending> PENDING = new ArrayDeque<>();
    /** When the input waiting now is due ({@link System#nanoTime}). */
    private static long dueAt;
    /** The screen the waiting input was meant for: if another one is open by its moment, it is dropped. */
    private static Object screenFor;

    /**
     * Does a module's input in an open screen (a cursor move, a key press) a sub-tick moment later: the first one in a
     * tick is held back by a Gaussian amount, and everything after it in that tick waits behind it, so the order is
     * always kept. With the jitter off, or nothing open, it happens at once (unless earlier input is still waiting).
     */
    public static void screen(Runnable input) {
        Minecraft mc = Minecraft.getInstance();
        if (PENDING.isEmpty() && (mc.gui.screen() == null || !on())) {
            input.run();
            return;
        }
        if (PENDING.isEmpty()) {
            dueAt = System.nanoTime() + Math.round(screenDelayMs(rnd().nextGaussian(), spreadMs()) * 1_000_000);
            screenFor = mc.gui.screen();
        }
        PENDING.addLast(new Pending(input, true));
    }

    /**
     * A step that has to come after the module's screen input still waiting (letting go of the cursor, picking up the
     * held keys once the inventory has closed): done at once when nothing is waiting, otherwise right after it, whether
     * or not the screen is still open by then.
     */
    public static void after(Runnable step) {
        if (PENDING.isEmpty()) {
            step.run();
            return;
        }
        PENDING.addLast(new Pending(step, false));
    }

    /**
     * How long a screen input is held back: the size of a Gaussian draw (a person's input lands a little after the
     * moment, never before), at most {@link #SCREEN_MAX_MS} so it's still before the next tick.
     */
    static double screenDelayMs(double z, double sd) {
        return Math.min(SCREEN_MAX_MS, Math.abs(clip(z, sd)));
    }

    /** Whether a module's screen input is still waiting for its moment. */
    public static boolean screenPending() {
        return !PENDING.isEmpty();
    }

    /** Each frame: the waiting screen input whose moment has come. */
    public static void frame() {
        if (!PENDING.isEmpty() && System.nanoTime() >= dueAt) flush();
    }

    /**
     * Does all the waiting screen input now. Called at the start of each tick, so a module always sees the outcome of
     * the input it gave last tick, however few frames there were in between.
     */
    public static void flush() {
        Object open = Minecraft.getInstance().gui.screen();
        while (!PENDING.isEmpty()) {
            Pending p = PENDING.pollFirst();
            // the screen closed or changed in the meantime (the player shut it, the game opened another): a key meant
            // for an inventory must not land in game or in a chat box
            if (!p.inScreen() || (open == screenFor && open != null)) p.run().run();
            open = Minecraft.getInstance().gui.screen();
        }
        screenFor = null;
    }
}
