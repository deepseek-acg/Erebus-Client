package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.combat.clicker.ClickerMath;
import dev.erebus.client.module.combat.clicker.ClickerRealism;
import dev.erebus.client.module.combat.clicker.RealisticPace;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.client.Minecraft;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Auto Clicker's click rhythm, shared with Silent Aura's CPS mode and Fast Place's clicker: a click speed
 * that wanders between the two ends of the CPS range, Gaussian jitter on every gap, and the finger lift that clears the
 * game's attack lockout. They use the same code and the same CPS settings ({@link Knobs}), so a CPS set in one clicks
 * the same way in the others. Realistic mode belongs to Auto Clicker only: the module passes its switch and values in,
 * and the others have none.
 *
 * <p>The schedule runs on its own timeline rather than from the tick a click went out on (see {@link ClickerMath#slot}),
 * so the rate averages out at the set speed. On it, no two clicks are closer than one click at the high end of the
 * range. A pause longer than {@link #PAUSE} starts the rhythm fresh instead of making up a backlog.
 */
public final class ClickRhythm {
    private static final Minecraft mc = Minecraft.getInstance();

    /** A pause longer than this starts the rhythm fresh: a click already due is dropped rather than made up for. */
    static final long PAUSE = 250_000_000L;

    /** Auto Clicker's rhythm settings, made once for each module that clicks this way. */
    public static final class Knobs {
        public final RangeSetting cps;
        public final NumberSetting jitter;
        public final NumberSetting drift;

        /** The settings, shown only while {@code shown} says so. */
        public Knobs(BooleanSupplier shown) {
            cps = new RangeSetting("CPS", "How many times to click per second.", 8, 12, 1, 20, 0.5).visibleWhen(shown);
            jitter = new NumberSetting("Jitter", "Random timing variation added to each gap between clicks.", 16, 0,
                    60, 1).unit(" ms").visibleWhen(shown);
            drift = new NumberSetting("Speed change", "How often the click speed picks a new pace to drift toward.",
                    0.9, 0.2, 3, 0.1).unit(" s").visibleWhen(shown);
        }
    }

    private final Knobs knobs;
    /** Whether Realistic mode is on, or null for a rhythm without it (Silent Aura). */
    private final BooleanSupplier realisticOn;
    /** Realistic mode's values, read before each gap (null with {@link #realisticOn}). */
    private final Supplier<RealisticPace.Config> realisticConfig;
    /** Realistic mode's hold and its slow or fast periods. */
    private final RealisticPace pace = new RealisticPace();
    /** When the next click is due (0 = not started), when the speed picks its next value, and where it is heading. */
    private long nextClick;
    private long nextDrift;
    /** The last click's place on that timeline (0 = none). */
    private long lastClick;
    private double cps;
    private double targetCps;
    /** The speed the last gap ran at, after Realistic mode (for the module list). */
    private double speed;
    /** Whether the attack key was let go of for a tick to clear the game's miss lockout (pressed again next tick). */
    private boolean released;

    public ClickRhythm(Knobs knobs) {
        this(knobs, null, null);
    }

    ClickRhythm(Knobs knobs, BooleanSupplier realisticOn, Supplier<RealisticPace.Config> realisticConfig) {
        this.knobs = knobs;
        this.realisticOn = realisticOn;
        this.realisticConfig = realisticConfig;
    }

    /** Starts over: no rhythm and no speed yet. The key itself is {@link #putBack put back} separately. */
    public void reset() {
        lastClick = 0;
        nextClick = 0;
        nextDrift = 0;
        cps = 0;
        targetCps = 0;
        speed = 0;
        pace.reset();
    }

    /** Not clicking right now: the next click is the first of a new run, which goes out at once. */
    public void stop() {
        nextClick = 0;
        pace.reset();
    }

    /** Forgets the last click too, for a world change: there is nothing from the last world to keep a gap from. */
    void forgetLast() {
        lastClick = 0;
        nextClick = 0;
        pace.reset();
    }

    /** Whether a rhythm is running (a click has been scheduled). */
    public boolean running() {
        return nextClick != 0;
    }

    /** The current speed, after Realistic mode, for the module list. */
    public double cps() {
        return speed;
    }

    /** Your own press went down this tick, and the game clicks for it: the next click comes one gap later. */
    public void pressed(long now) {
        nextClick = now + gapNanos(now);
    }

    /**
     * Whether a click is due now. The first click of a run goes out at once (one click at the high end of the set
     * speed after the last one, at the soonest). A {@code loaded} click was held for an opponent coming into reach
     * and goes out whatever the rhythm says (see {@link ClickerMath#dueNow}).
     */
    public boolean due(long now, boolean loaded) {
        if (nextClick != 0 && now - nextClick > PAUSE) {
            nextClick = now; // stalled for a while: start fresh, no backlog, and a new hold
            pace.reset();
        }
        long floor = ClickerMath.earliest(lastClick, now, knobs.cps.high());
        if (ClickerMath.dueNow(loaded, nextClick, now, floor)) return true;
        if (nextClick == 0) nextClick = floor; // the first click waits for the speed's floor
        return false;
    }

    /**
     * A click is being held back for someone about to arrive: one that comes due meanwhile is not made up for later.
     * The hold itself goes on, so Realistic mode's tiring does not start over.
     */
    void hold(long now) {
        nextClick = ClickerMath.heldBack(nextClick, now);
    }

    /** A click went out now: schedules the next one. */
    public void clicked(long now) {
        lastClick = ClickerMath.slot(nextClick, now);
        nextClick = lastClick + gapNanos(now);
    }

    /**
     * The gap before the next click: a speed that drifts between the two ends of the CPS range, plus Gaussian jitter.
     * With Realistic mode on, the target also moves with the current slow or fast period and the gap runs at the speed
     * left after the long hold's fatigue drop.
     */
    private long gapNanos(long now) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double lo = knobs.cps.low(), hi = knobs.cps.high();
        if (cps <= 0) cps = lo + r.nextDouble() * (hi - lo);
        if (now >= nextDrift) {
            targetCps = lo + r.nextDouble() * (hi - lo);
            nextDrift = now + (long) (knobs.drift.get() * (0.6 + 0.8 * r.nextDouble()) * 1e9);
        }
        boolean real = realisticOn != null && realisticOn.getAsBoolean();
        double target = targetCps;
        double fatigue = 0;
        if (real) {
            RealisticPace.Config config = realisticConfig.get();
            target = pace.target(now, targetCps, hi, config, r);
            fatigue = pace.fatigueCps(now, config);
        }
        cps += (target - cps) * 0.25;
        speed = real ? ClickerRealism.speed(cps, fatigue) : cps;
        double base = 1000.0 / speed; // ms per click at the current speed
        // the client-wide sub-tick jitter on the gap, then the module's own on top
        double ms = Jitter.ms(base) + r.nextGaussian() * knobs.jitter.get();
        ms = Math.max(1000.0 / hi, Math.min(base * 2.5, ms)); // no faster than the high end, no wild pause either
        return (long) (ms * 1e6);
    }

    // =====================================================================================================
    // The finger lift
    // =====================================================================================================

    /** Whether the game's attack lockout is on right now (a swing at nothing, or a menu held the button). */
    boolean locked() {
        return ((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() > 0;
    }

    /**
     * Clears the game's attack lockout the way a finger does, by letting go of the button. A swing at nothing locks
     * attacks for 10 ticks, and a menu that was open locks them until the button is released; held down, neither
     * clears early, so every click into it is thrown away. A human clicking fast releases the button between clicks
     * and never sees either, so for one tick the key goes up and the game clears the lockout itself
     * ({@code Minecraft.continueAttack} zeroes it when the key is up). A block break gets nowhere while the lockout is
     * on, so none is held up by it. True when the key was let go of this tick.
     */
    boolean lift() {
        if (!locked()) return false;
        mc.options.keyAttack.setDown(false); // this tick's attack step sees the button up and clears the lockout
        released = true;
        return true;
    }

    /**
     * Lets go of the button along with the swing at nothing that goes out this tick (see {@link ClickerMath#tap}). The
     * click is already queued: the game swings, starts its lockout, sees the button up and clears it, all in this tick.
     */
    void tap() {
        mc.options.keyAttack.setDown(false);
        released = true;
    }

    /**
     * Ends a one-tick lift at the start of the next tick: the key is down again, as your finger still holds it. While
     * another module has the hands it stays up until that module is done with them.
     */
    void endLift(Object owner) {
        if (!released || InputLock.heldByOther(owner)) return;
        released = false;
        if (mc.gui.screen() == null) mc.options.keyAttack.setDown(InputSim.heldPhysically(mc.options.keyAttack));
    }

    /** Puts the key back as your finger has it, for a module turning off mid-lift. */
    void putBack(Object owner) {
        if (released && !InputLock.heldByOther(owner) && mc.player != null && mc.gui.screen() == null)
            mc.options.keyAttack.setDown(InputSim.heldPhysically(mc.options.keyAttack));
        released = false;
    }
}
