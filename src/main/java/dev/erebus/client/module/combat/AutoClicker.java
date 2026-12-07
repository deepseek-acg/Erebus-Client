package dev.erebus.client.module.combat;

import dev.erebus.client.CombatMode;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.clicker.ClickerMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Clicks attack for you while you hold left click, with a click speed that wanders between two values and Gaussian
 * jitter on every gap, so the rhythm looks like a hand rather than a metronome. Real attack clicks only: the game's own
 * attack step does the rest.
 *
 * <p>No two rhythm gaps are closer than one click at the high end of the CPS range, and clicks land on game ticks, so
 * the rate stays at or below that end. A click only goes out while the game's own crosshair is on an entity, because
 * that is the only thing an extra click can do: block breaking is left to the key you hold (a click on the block would
 * only do what the held key already does), and a click at nothing resets the weapon's charge and starts the game's
 * 10-tick pause after a swing. That pause and a cold charge were what made the first hit of a fight late: the clicker
 * kept clicking at the air while the crosshair was off the opponent, so Trigger Bot's first charged hit had to wait
 * for both. Trigger Bot is the other half: while
 * it has someone in its sights, the clicker stands down (with Pause for Trigger Bot on), so the charged hit it is
 * waiting for isn't cut short by a spam click.
 *
 * <p>With Preemptive on it also starts before an opponent is actually in reach: while someone is closing on the
 * crosshair, a click is held for them, so it goes out on the very tick they come into reach, with the weapon left
 * charging the whole approach (the clicker itself never spends it on the way in). That is the first hit of the fight,
 * instead of one click gap after they arrive. Nothing is swung at the air to get ready: only the readiness moves, and
 * the module list shows {@code armed} with the time to their entry.
 *
 * <p>If the game's attack lockout is already on (from your own swing at nothing, or a menu that was open with the
 * button held), it lets go of the attack key for one tick, the way a finger does between clicks, so the game clears
 * the lockout and the next click is not thrown away.
 *
 * <p>Its <b>1.8 mode</b> fits the whole client to a server that fights the 1.8 way: the attack cooldown the client
 * shows locally doesn't exist there, so the modules that wait for it stop waiting (see {@link CombatMode}), and the
 * modules that need something a 1.8 server doesn't have — shields, end crystals, respawn anchors, totems, elytra —
 * are switched off and kept off while it is on. This clicker never waited for the charge either way: it is 1.8-style
 * spam clicking by design.
 */
public final class AutoClicker extends Module {
    /** A pause longer than this starts the rhythm fresh: a click already due is dropped rather than made up for. */
    private static final long PAUSE = 250_000_000L;
    /** The farthest outside reach an opponent closing on the crosshair is looked at, in blocks. */
    private static final double MAX_REACH_OUT = 6;
    /** The longest anyone is watched for before they arrive: 2 s (40 ticks). A slower approach isn't "about to" arrive. */
    private static final double WATCH_TICKS = 40;

    private final RangeSetting cpsRange;
    private final NumberSetting jitter;
    private final NumberSetting drift;
    private final BoolSetting preemptive;
    private final NumberSetting lookAhead;
    private final BoolSetting pauseForTrigger;
    private final BoolSetting legacyMode;

    /** When the next click is due (0 = not started), when the speed picks its next value, and where it is heading. */
    private long nextClick;
    private long nextDrift;
    private long lastClick;
    private double cps;
    private double targetCps;
    private String why;
    /** Whether the attack key was let go of for a tick to clear the game's miss lockout (pressed again next tick). */
    private boolean released;
    /** Whether the attack button was down when the clicker last looked, so a press can be told from a hold. */
    private boolean held = true;
    /** The opponent a click is already being held for: still out of reach, but closing on the crosshair. */
    private Approach armed;

    /** Someone predicted to come into reach, and the ticks until they do (for the module list). */
    private record Approach(String name, double ticks) {
    }

    public AutoClicker() {
        super("Auto Clicker", "Clicks attack for you while you hold left click, at a click speed that wanders between two values "
                + "with Gaussian jitter on every gap. Only clicks while the game's crosshair is on someone, so it never spends your "
                + "weapon's charge or the game's pause after a swing at nothing, and it stands down while Trigger Bot has a target. "
                + "It gets ready before an opponent is in reach, so the first click lands the tick they arrive. Its 1.8 mode "
                + "fits the whole client to a server without the attack cooldown. Real attack clicks only.",
                Category.COMBAT);
        group("Compatibility");
        legacyMode = add(new BoolSetting("1.8 mode", "Play a server that fights the 1.8 way: its attacks have no cooldown, so a click "
                + "never has to wait for the client's charge. Trigger Bot, Auto P Crit, Hit Select, W Tap and Auto Pearl stop waiting for "
                + "it, and every click counts as a full hit. Modules that need something a 1.8 server doesn't have are switched off and kept "
                + "off while this is on: Shield Breaker, Crystal Aura, Crystal Guard, Auto Hit Crystal, Anchor Aura, Auto Safe Anchor, Auto "
                + "Totem, Anti D-Tap and Elytra Fly. Which ones were on is remembered, and they come back when this is turned off. It fits "
                + "the modules to a 1.8 server's rules; it does not change the game version the client speaks. The module list "
                + "shows 1.8 while it is on.", false));
        // a player flipping it should hear what it switched off; loading a config is silent (CombatMode.apply does both)
        legacyMode.onChange(on -> CombatMode.apply(mc.player != null));
        group("Clicking");
        cpsRange = add(new RangeSetting("CPS", "Click speed range, in clicks per second: the speed wanders between the two ends, so it "
                + "never holds one rate. Drag either end of the slider to set the slowest and the fastest speed.", 8, 12, 1, 20, 0.5)
                .legacy("min_cps", "max_cps"));
        jitter = add(new NumberSetting("Jitter", "Gaussian noise added to every gap between clicks (standard deviation).", 16, 0, 60, 1)
                .unit(" ms"));
        drift = add(new NumberSetting("Speed change", "How often the click speed picks a new value to drift towards.", 0.9, 0.2, 3, 0.1)
                .unit(" s"));
        group("Preemptive");
        preemptive = add(new BoolSetting("Preemptive", "Start on an opponent before they are in reach: while someone is closing on your "
                + "crosshair, a click is held for them, so it goes out on the first tick they are in reach, with the weapon left charging "
                + "the whole way (unless something else spent the charge). It never swings at the air to get ready, which would reset your "
                + "charge and start the game's 10-tick pause, and it goes out even if that is only a tick after the last click: the set "
                + "speed is a floor between rhythm clicks, and one attack a tick (20 CPS) is the fastest this can ever go. The module list "
                + "names whoever is closing and shows `armed` once the click is held for them.", true));
        lookAhead = add(new NumberSetting("Look ahead", "How long before an opponent enters reach the clicker gets ready. Longer starts "
                + "earlier and covers a faster approach, up to a second; shorter only readies for someone really about to arrive.",
                300, 0, 1000, 10).unit(" ms").visibleWhen(preemptive::get));
        group("Trigger Bot");
        pauseForTrigger = add(new BoolSetting("Pause for Trigger Bot", "Stop clicking while Trigger Bot has someone in its sights, "
                + "so its own hit lands instead of being cut short by a spam click.", true));
    }

    /** Whether 1.8 mode is on: this switch fits the whole client to a server without the 1.9 attack cooldown. */
    public boolean onePointEight() {
        return legacyMode.get();
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        reset();
    }

    /** Starts over: no rhythm, no reason, and the attack key back as your finger has it. */
    private void reset() {
        if (released && mc.player != null && mc.screen == null) mc.options.keyAttack.setDown(InputSim.heldPhysically(mc.options.keyAttack));
        released = false;
        held = true; // turning it on mid-hold is a hold, not a press: the first click doesn't wait a gap
        armed = null;
        lastClick = 0;
        stop(null);
        nextDrift = 0;
        cps = 0;
        targetCps = 0;
    }

    @Override
    public String suffix() {
        Approach a = armed;
        String s = a != null ? String.format(Locale.ROOT, "armed · %s %.2fs", a.name(), a.ticks() * 0.05)
                : why != null ? why
                : nextClick == 0 ? null : String.format(Locale.ROOT, "%.1f cps", cps);
        return CombatMode.mark(s); // the mode is client-wide: show it in the module list while it is on
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) { // a world change leaves nothing from the last one to click at
            lastClick = 0;
            stop(null);
            return;
        }
        if (released) { // the one-tick release is over: the key is down again, as your finger still holds it
            released = false;
            if (mc.screen == null) mc.options.keyAttack.setDown(InputSim.heldPhysically(mc.options.keyAttack));
        }
        boolean down = InputSim.heldPhysically(mc.options.keyAttack);
        boolean press = down && !held; // the finger went down on this tick: the game's own input step clicks for it
        held = down;
        if (!down) { // only while you hold left click (your finger on it, not the key's state: the one-tick release lets it go)
            stop(null);
            return;
        }
        if (!ready()) return;
        long now = System.nanoTime();
        if (!onEntity()) {
            // nobody in the crosshair to hit yet: get ready for someone about to be, and leave the button alone
            watchForEntry();
            return;
        }
        boolean loaded = armed != null; // a click has been waiting for them since they were still out of reach
        if (unstick()) return; // the game's lockout clears this tick; the click held for them goes out on the next
        armed = null;
        clickIfDue(now, press, loaded);
    }

    /**
     * Clicks when one is due. The first click of a hold goes out at once (one click at the high end of the set speed
     * after the last one, at the soonest), unless the button itself went down this tick, because the game clicks for that
     * press: turning the clicker on mid-hold, or bringing the crosshair back onto someone, used to wait a whole gap, and
     * that gap was the difference between your first hit and theirs.
     *
     * <p>A {@code loaded} click is the one held for an opponent coming into reach. It goes out the moment the crosshair
     * is on them, whatever the rhythm and the set speed's floor say: it was waiting for them, not for a gap, and waiting
     * past their first reachable tick is how the first hit of a fight is lost. Clicks land on ticks, so the fastest it
     * can ever go is one attack a tick (20 CPS), and the rhythm carries on from it.
     */
    private void clickIfDue(long now, boolean press, boolean loaded) {
        if (press) { // the press itself was a click: the next one comes one gap later
            nextClick = now + gapNanos(now);
            return;
        }
        if (nextClick != 0 && now - nextClick > PAUSE) nextClick = now; // stalled for a while: start fresh, no backlog
        long floor = earliest(now);
        if (!ClickerMath.dueNow(loaded, nextClick, now, floor)) {
            if (nextClick == 0) nextClick = floor; // the first click waits for the speed's floor
            return;
        }
        click(now);
    }

    /** Whether the hands and the view are free for a click right now. */
    private boolean ready() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return idle("menu open");
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return idle(null);
        if (Freecam.active() != null) return idle("freecam"); // attack clicks are blocked while the camera is out
        if (InputLock.heldByOther(this)) return idle(InputLock.holderName() + " has the hands");
        if (pauseForTrigger.get() && TriggerBot.engaged()) return idle("trigger bot");
        why = null;
        return true;
    }

    private boolean idle(String reason) {
        stop(reason);
        return false;
    }

    /**
     * Watches the opponents closing on the crosshair while nobody is in reach. One who is about to arrive gets a click
     * held for them, so it goes out on the first tick they are in reach, with the weapon left charging the whole way
     * (nothing was thrown away at the air). No click goes out here, and no time is written down: a prediction that comes
     * true early or late can't make the click wait, because the click is not on a clock at all. Anyone still farther
     * out than Look ahead is only named, so the module list shows what is being watched before it is armed.
     */
    private void watchForEntry() {
        Approach a = preemptive.get() ? approach() : null;
        if (a == null) {
            stop("nothing to hit");
            return;
        }
        // 0 still means "get ready on the tick before they arrive", not "never": a click held at the last moment is
        // still there for their first reachable tick
        if (a.ticks() > Math.max(1, lookAhead.get() / 50.0)) { // watched, but not close enough to hold a click for yet
            armed = null;
            why = String.format(Locale.ROOT, "closing · %s %.1fs", a.name(), a.ticks() * 0.05);
            return;
        }
        armed = a;
        why = null;
    }

    /**
     * The opponent who will come into reach soonest while you look at them, or null. Only someone actually closing the
     * gap counts (a strafe or a retreat never arrives), and only someone the crosshair is already on the line of, so the
     * click it is held for is one that lands.
     */
    private Approach approach() {
        double reach = mc.player.entityInteractionRange();
        double maxGap = MAX_REACH_OUT;
        Vec3 eye = mc.player.getEyePosition(1f);
        Vec3 view = mc.player.getViewVector(1f);
        // movement over the last tick, for both of us: a remote player's deltaMovement is not what it moves by (the
        // client moves them with its own position packets), while x - xo is exactly the step everyone took
        double ourX = mc.player.getX() - mc.player.xo, ourY = mc.player.getY() - mc.player.yo, ourZ = mc.player.getZ() - mc.player.zo;
        AABB around = mc.player.getBoundingBox().inflate(reach + maxGap + 1);
        Approach best = null;
        for (LivingEntity le : mc.level.getEntitiesOfClass(LivingEntity.class, around,
                e -> e != mc.player && e.isAlive() && !e.isRemoved() && !e.isSpectator())) {
            AABB box = le.getBoundingBox();
            double gap = Math.sqrt(box.distanceToSqr(eye)) - reach; // blocks until the nearest part of them is in reach
            if (gap <= 0 || gap > maxGap) continue;
            double relX = (le.getX() - le.xo) - ourX, relY = (le.getY() - le.yo) - ourY, relZ = (le.getZ() - le.zo) - ourZ;
            Vec3 to = box.getCenter().subtract(eye);
            double ticks = ClickerMath.ticksToClose(gap, ClickerMath.closing(to.x, to.y, to.z, relX, relY, relZ));
            if (!(ticks <= WATCH_TICKS)) continue; // not closing, too slow to count, or no reading at all
            // the crosshair has to be on them once they arrive, or the click it is held for is one at nothing
            AABB pick = box.inflate(le.getPickRadius());
            if (!pick.contains(eye) && pick.clip(eye, eye.add(view.scale(reach + gap + 0.5))).isEmpty()) continue;
            if (best == null || ticks < best.ticks()) best = new Approach(le.getName().getString(), ticks);
        }
        return best;
    }

    /**
     * Clears the game's attack lockout the way a finger does, by letting go of the button. A swing at nothing locks
     * attacks for 10 ticks, and a menu that was open locks them until the button is released; held down, neither
     * clears early, so every click into it is thrown away (a swing at air every few clicks held the real rate to about
     * 2 a second, and closing a menu with the button held stopped it altogether). A human clicking fast releases the
     * button between clicks and never sees either, so for one tick the key goes up and the game clears the lockout
     * itself. It only runs with the crosshair on an entity (see {@code onPreTick}), so it never lets go of a block break.
     */
    private boolean unstick() {
        int lock = ((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime();
        if (lock <= 0) return false;
        mc.options.keyAttack.setDown(false); // this tick's attack step sees the button up and clears the lockout
        released = true;
        return true;
    }

    /** Whether the game's crosshair is on an entity right now, the only thing an extra click can do. */
    private boolean onEntity() {
        Entity camera = mc.getCameraEntity();
        HitResult hit = camera == null ? null : mc.player.raycastHitResult(1f, camera);
        return hit instanceof EntityHitResult;
    }

    /** Not clicking right now (with the reason shown in the module list, or null): the next hold starts fresh. */
    private void stop(String reason) {
        why = reason;
        nextClick = 0;
        armed = null;
    }

    /** The earliest another click may go out, so a flickering crosshair can't click faster than the set speed. */
    private long earliest(long now) {
        return ClickerMath.earliest(lastClick, now, cpsRange.high());
    }

    /** Sends one click and schedules the next. */
    private void click(long now) {
        if (!InputSim.click(mc.options.keyAttack)) {
            stop("bind attack");
            return;
        }
        lastClick = now;
        // On the schedule's own timeline, not from the tick the click went out on: clicks land on 50 ms ticks, and
        // measuring from the tick held every setting under 20 CPS to two ticks a click, at most 10 CPS. Each gap is
        // still no shorter than one click at the high end, so the rate averages out at the set speed without bursting
        // after a late tick.
        long base = nextClick == 0 ? now : Math.min(nextClick, now);
        nextClick = Math.max(base + gapNanos(now), ClickerMath.earliest(lastClick, now, cpsRange.high()));
        armed = null;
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
