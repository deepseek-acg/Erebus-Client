package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Clicks attack for you while you hold left click, with a click speed that wanders between two values and Gaussian
 * jitter on every gap, so the rhythm looks like a hand rather than a metronome. Real attack clicks only: the game's own
 * attack step does the rest.
 *
 * <p>The gap is never shorter than one click at the high end of the CPS range, and clicks land on game ticks, so the
 * real rate stays at or below that end. Block breaking is untouched. In survival the key you hold does the breaking, and the game ignores an
 * extra click on the block it is already destroying instead of restarting its progress, so a block in reach breaks at
 * its normal speed. In creative an extra click would break the block at once, so it holds back while your crosshair is
 * on a block. Trigger Bot is the other half: while it has someone in its sights, the clicker stands down (with Pause
 * for Trigger Bot on), so the charged hit it is waiting for isn't cut short by a spam click.
 */
public final class AutoClicker extends Module {
    /** A pause longer than this starts the rhythm fresh; a shorter one resumes one gap later. */
    private static final long PAUSE = 250_000_000L;

    private final RangeSetting cpsRange;
    private final NumberSetting jitter;
    private final NumberSetting drift;
    private final BoolSetting pauseForTrigger;

    /** When the next click is due (0 = not started), when the speed picks its next value, and where it is heading. */
    private long nextClick;
    private long nextDrift;
    private double cps;
    private double targetCps;
    private String why;

    public AutoClicker() {
        super("Auto Clicker", "Clicks attack for you while you hold left click, at a click speed that wanders between two values "
                + "with Gaussian jitter on every gap. Block breaking carries on as usual, and it stands down while Trigger Bot has a "
                + "target. Real attack clicks only.",
                Category.COMBAT);
        group("Clicking");
        cpsRange = add(new RangeSetting("CPS", "Click speed range, in clicks per second: the speed wanders between the two ends, so it "
                + "never holds one rate. Drag either end of the slider to set the slowest and the fastest speed.", 8, 12, 1, 20, 0.5)
                .legacy("min_cps", "max_cps"));
        jitter = add(new NumberSetting("Jitter", "Gaussian noise added to every gap between clicks (standard deviation).", 16, 0, 60, 1)
                .unit(" ms"));
        drift = add(new NumberSetting("Speed change", "How often the click speed picks a new value to drift towards.", 0.9, 0.2, 3, 0.1)
                .unit(" s"));
        group("Trigger Bot");
        pauseForTrigger = add(new BoolSetting("Pause for Trigger Bot", "Stop clicking while Trigger Bot has someone in its sights, "
                + "so its charged hit lands instead of being cut short by a spam click.", true));
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        reset();
    }

    /** Starts over: no rhythm, no reason. */
    private void reset() {
        stop(null);
        nextDrift = 0;
        cps = 0;
        targetCps = 0;
    }

    @Override
    public String suffix() {
        if (why != null) return why;
        return nextClick == 0 ? null : String.format(Locale.ROOT, "%.1f cps", cps);
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) return;
        if (!ready()) return;
        long now = System.nanoTime();
        if (nextClick == 0) { // the press itself was a click: the next one comes one gap later
            nextDrift = now;
            nextClick = now + gapNanos(now);
            return;
        }
        if (now - nextClick > PAUSE) nextClick = now; // stalled for a while: start fresh, no backlog
        if (now < nextClick) return;
        if (!InputSim.click(mc.options.keyAttack)) {
            stop("bind attack");
            return;
        }
        // From the click just made, never earlier than one click at the high end of the CPS range and never from a due
        // time in the past: clicks land on game ticks, so this is what keeps the real rate at or below that end.
        nextClick = Math.max(now + floorNanos(), nextClick + gapNanos(now));
    }

    /** Whether it may click right now; if not, the schedule is cleared (with the reason, when there is one). */
    private boolean ready() {
        if (!mc.options.keyAttack.isDown()) { // only while you hold left click
            stop(null);
            return false;
        }
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed() || mc.player.isSpectator() || mc.player.isDeadOrDying()
                || mc.player.isHandsBusy() || Freecam.active() != null || InputLock.heldByOther(this)) {
            stop(null);
            return false;
        }
        if (pauseForTrigger.get() && TriggerBot.engaged()) {
            stop("trigger bot");
            return false;
        }
        why = null;
        if (mc.player.getAbilities().instabuild && onBlock()) {
            stop(null); // in creative a click breaks the block at once: the held key does the breaking
            return false;
        }
        return true;
    }

    /** Whether the game's crosshair is on a block right now. */
    private boolean onBlock() {
        Entity camera = mc.getCameraEntity();
        HitResult hit = camera == null ? null : mc.player.raycastHitResult(1f, camera);
        return hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK;
    }

    /** Not clicking right now (with the reason shown in the module list, or null): the next hold starts fresh. */
    private void stop(String reason) {
        why = reason;
        nextClick = 0;
    }

    /** The shortest gap between two clicks: one click at the fastest speed. */
    private long floorNanos() {
        return (long) (1000.0 / Math.max(cpsRange.high(), 1) * 1e6);
    }

    /** The gap before the next click: a speed that drifts between the two ends of the CPS range, plus Gaussian jitter. */
    private long gapNanos(long now) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double lo = cpsRange.low(), hi = cpsRange.high();
        if (cps <= 0) cps = lo + r.nextDouble() * (hi - lo);
        if (now >= nextDrift) {
            targetCps = lo + r.nextDouble() * (hi - lo);
            nextDrift = now + (long) (drift.get() * (0.6 + 0.8 * r.nextDouble()) * 1e9);
        }
        cps += (targetCps - cps) * 0.25;
        double base = 1000.0 / cps; // ms per click at the current speed
        double ms = base + r.nextGaussian() * jitter.get();
        ms = Math.max(1000.0 / hi, Math.min(base * 2.5, ms)); // no faster than the high end, no wild pause either
        return (long) (ms * 1e6);
    }
}
