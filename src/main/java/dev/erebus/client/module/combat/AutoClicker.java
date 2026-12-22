package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.clicker.ClickerMath;
import dev.erebus.client.module.combat.clicker.RealisticPace;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Clicks attack for you while you hold left click, with a click speed that wanders between two values and Gaussian
 * jitter on every gap, so the rhythm looks like a hand rather than a metronome. Real attack clicks only: the game's own
 * attack step does the rest.
 *
 * <p>No two rhythm gaps are closer than one click at the high end of the CPS range, and clicks land on game ticks, so
 * the rate stays at or below that end. A click goes out even when no opponent is in reach, so the clicker is already
 * running when someone enters range; it only holds back while the crosshair is on a block inside reach, because the
 * key you hold already breaks that block, and for someone just about to arrive (Preemptive, below). A swing at nothing
 * can spend the weapon's charge and start the game's 10-tick pause, which the finger lift below clears. Trigger Bot is
 * the other half: while it has someone in its sights, the clicker stands down (with Pause for Trigger Bot on), so the
 * charged hit it is waiting for isn't cut short by a spam click.
 *
 * <p>With Preemptive on it also watches opponents closing on the crosshair. When one is about to enter reach, a click
 * is held for them and nothing is swung at the air meanwhile, so it goes out on the first tick they are in reach that
 * the game can attack, whatever the rhythm and the set speed say. That is the first hit of the fight, instead of one
 * click gap after they arrive. The module list shows {@code armed} with the time to their entry.
 *
 * <p>If the game's attack lockout is already on (from your own swing at nothing, or a menu that was open with the
 * button held), it lets go of the attack key for one tick, the way a finger does between clicks, so the game clears
 * the lockout and the next click is not thrown away. A lockout still on when the crosshair is on a block is cleared
 * first too, so the held key does not wait it out.
 *
 * <p>On the client's legacy side (see {@link LegacyMode}) it clicks for a server that fights the 1.8 way: the attack
 * cooldown the client shows locally doesn't exist there, so every click counts as a full hit and the modules that
 * wait for the charge stop waiting. This clicker never waited for it either way: it is 1.8-style spam clicking by
 * design. Which side the client is on is chosen in the dashboard, not here.
 *
 * <p>Realistic mode (off by default) makes a long hold tiring and adds random slow and fast periods. After Drift after
 * seconds of continuous clicking the speed loses Drift CPS for every further second, up to Max drift. A slow or fast
 * period moves the speed target by up to Phase drift of the set speed for Phase length, about every Phase frequency
 * seconds; Fast chance sets how often it speeds up instead of slowing down. The module list shows the speed it is
 * really clicking at.
 *
 * <p>The rhythm and the finger lift live in {@link ClickRhythm}, which Silent Aura's CPS mode clicks with too, with the
 * same CPS settings; Realistic mode is Auto Clicker's only. This module adds the hold, the block check and Preemptive.
 */
public final class AutoClicker extends Module {
    /** The farthest outside reach an opponent closing on the crosshair is looked at, in blocks. */
    private static final double MAX_REACH_OUT = 6;
    /** The longest anyone is watched for before they arrive: 2 s (40 ticks). A slower approach isn't "about to" arrive. */
    private static final double WATCH_TICKS = 40;

    private final ClickRhythm.Knobs knobs = new ClickRhythm.Knobs(() -> true);
    /** The click rhythm Silent Aura's CPS mode shares. */
    private final ClickRhythm rhythm;
    /** Realistic mode: Auto Clicker only, not shared with Silent Aura. */
    private final BoolSetting realistic;
    /** Realistic mode's values, read by the rhythm before each gap. */
    private final Supplier<RealisticPace.Config> realisticConfig;
    private final BoolSetting preemptive;
    private final NumberSetting lookAhead;
    private final BoolSetting pauseForTrigger;

    private String why;
    /** Whether the attack button was down when the clicker last looked, so a press can be told from a hold. */
    private boolean held = true;
    /** The opponent a click is already being held for: still out of reach, but closing on the crosshair. */
    private Approach armed;

    /** Someone predicted to come into reach, and the ticks until they do (for the module list). */
    private record Approach(String name, double ticks) {
    }

    public AutoClicker() {
        super("Auto Clicker", "Clicks attack for you while you hold left click, even with no target in reach. Click "
                + "speed drifts within the range, and it only holds back while your crosshair is on a block in reach.",
                Category.COMBAT);
        group("Clicking");
        add(knobs.cps.legacy("min_cps", "max_cps"));
        add(knobs.jitter);
        add(knobs.drift);
        group("Realistic");
        realistic = add(new BoolSetting("Realistic mode", "idk why you would use this", false));
        NumberSetting driftAfter = add(new NumberSetting("Drift after", "How long you can hold the clicker before "
                + "the click speed starts to fall, in seconds.", 4, 0, 30, 0.5).unit(" s")
                .visibleWhen(realistic::get));
        NumberSetting driftRate = add(new NumberSetting("Drift", "CPS lost for every second of hold after Drift "
                + "after.", 0.8, 0, 5, 0.1).unit(" CPS/s").visibleWhen(realistic::get));
        NumberSetting maxDrift = add(new NumberSetting("Max drift", "The most CPS a long hold can take off the click "
                + "speed.", 4, 0, 12, 0.5).unit(" CPS").visibleWhen(realistic::get));
        NumberSetting phaseEvery = add(new NumberSetting("Phase frequency", "How often a random slow or fast period "
                + "starts: seconds from the end of one period to the start of the next.", 2, 0.5, 20, 0.5)
                .unit(" s").visibleWhen(realistic::get));
        NumberSetting phaseLength = add(new NumberSetting("Phase length", "How long each slow or fast period lasts.",
                1.5, 0.2, 15, 0.1).unit(" s").visibleWhen(realistic::get));
        NumberSetting phaseAmount = add(new NumberSetting("Phase drift", "How far a slow or fast period moves the "
                + "click speed, as a share of the set speed.", 25, 1, 75, 1).unit("%").visibleWhen(realistic::get));
        NumberSetting fastChance = add(new NumberSetting("Fast chance", "Chance that a period speeds up instead of "
                + "slowing down.", 35, 0, 100, 5).unit("%").visibleWhen(realistic::get));
        realisticConfig = () -> new RealisticPace.Config(driftAfter.get(), driftRate.get(), maxDrift.get(),
                phaseEvery.get(), phaseLength.get(), phaseAmount.get() / 100.0, fastChance.get() / 100.0);
        rhythm = new ClickRhythm(knobs, realistic::get, realisticConfig);
        group("Preemptive");
        preemptive = add(new BoolSetting("Preemptive", "Start on an opponent before they enter reach: the click is "
                + "kept for them instead of swung at the air, and goes out as soon as they can be hit.", true));
        lookAhead = add(new NumberSetting("Look ahead", "How long before an opponent enters reach to prepare the click.",
                300, 0, 1000, 10).unit(" ms").visibleWhen(preemptive::get));
        group("Trigger Bot");
        pauseForTrigger = add(new BoolSetting("Pause for Trigger Bot", "Stop clicking while Trigger Bot has a target.", true));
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
        rhythm.putBack(this);
        held = true; // turning it on mid-hold is a hold, not a press: the first click doesn't wait a gap
        rhythm.reset();
        stop(null);
    }

    @Override
    public String suffix() {
        Approach a = armed;
        String s = a != null ? String.format(Locale.ROOT, "armed · %s %.2fs", a.name(), a.ticks() * 0.05)
                : why != null ? why
                : !rhythm.running() ? null : String.format(Locale.ROOT, "%.1f cps", rhythm.cps());
        return LegacyMode.mark(s); // the side is client-wide: show it in the module list while it is on
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) { // a world change leaves nothing from the last one to click at
            rhythm.forgetLast();
            stop(null);
            return;
        }
        rhythm.endLift(this); // a one-tick release is over: the key is down again, as your finger still holds it
        boolean down = InputSim.heldPhysically(mc.options.keyAttack);
        boolean press = down && !held; // the finger went down on this tick: the game's own input step clicks for it
        held = down;
        if (!down) { // only while you hold left click (your finger on it, not the key's state: the one-tick release lets it go)
            stop(null);
            return;
        }
        if (!ready()) return;
        long now = System.nanoTime();
        ClickerMath.Aim aim = aim();
        if (aim == ClickerMath.Aim.NOTHING) watchForEntry(); // be ready for someone about to enter reach
        ClickerMath.Action action = ClickerMath.action(aim, rhythm.locked(), armed != null);
        if (aim == ClickerMath.Aim.BLOCK) stop("block in reach");
        switch (action) {
            case PAUSE -> {
            }
            // clear a pending post-miss lockout; a block starts breaking on the next tick once the key is down again
            case LIFT -> rhythm.lift();
            case HOLD -> { // the click waits for them; your own press still counts as one
                if (press) rhythm.pressed(now);
                else rhythm.hold(now);
            }
            case CLICK -> {
                boolean onEntity = aim == ClickerMath.Aim.ENTITY;
                boolean loaded = onEntity && armed != null; // a click has waited for them since they were out of reach
                if (onEntity) armed = null;
                clickIfDue(now, press, loaded, onEntity);
            }
        }
    }

    /**
     * Clicks when one is due. The first click of a hold goes out at once (one click at the high end of the set speed
     * after the last one, at the soonest), unless the button itself went down this tick, because the game clicks for that
     * press: turning the clicker on mid-hold, or picking up again after a pause, used to wait a whole gap, and that gap
     * was the difference between your first hit and theirs.
     *
     * <p>A {@code loaded} click is the one held for an opponent coming into reach. It goes out the moment the crosshair
     * is on them and the game can accept a click, whatever the rhythm and the set speed's floor say: it was waiting for
     * them, not for a gap, and waiting past their first reachable tick is how the first hit of a fight is lost. Clicks
     * land on ticks, so the fastest it can ever go is one attack a tick (20 CPS), and the rhythm carries on from it.
     */
    private void clickIfDue(long now, boolean press, boolean loaded, boolean onEntity) {
        if (press) { // the press itself was a click: the next one comes one gap later
            rhythm.pressed(now);
            return;
        }
        if (rhythm.due(now, loaded)) click(now, onEntity);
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
     * Watches the opponents closing on the crosshair. One who is about to arrive gets a click held for them, so it goes
     * out on the first tick they are in reach that the game can click on them, whatever the rhythm and the set speed
     * say. Until then none goes at the air: it would lock attacks for the next tick, which may be the one they arrive
     * on, and reset the weapon's charge. No click goes out here, and no time is written down: the click is not on a
     * clock at all. Anyone still farther out than Look ahead is only named, so the module list shows what is being
     * watched before it is armed.
     */
    private void watchForEntry() {
        Approach a = preemptive.get() ? approach() : null;
        if (a == null) {
            armed = null;
            why = null;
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

    /** What the game's crosshair raycast hits this tick: a block in reach, an entity in reach, or nothing. */
    private ClickerMath.Aim aim() {
        Entity camera = mc.getCameraEntity();
        HitResult hit = camera == null ? null : mc.player.raycastHitResult(1f, camera);
        if (hit instanceof EntityHitResult) return ClickerMath.Aim.ENTITY;
        return hit instanceof BlockHitResult && hit.getType() == HitResult.Type.BLOCK
                ? ClickerMath.Aim.BLOCK : ClickerMath.Aim.NOTHING;
    }

    /** Not clicking right now (with the reason shown in the module list, or null): the next hold starts fresh. */
    private void stop(String reason) {
        why = reason;
        rhythm.stop();
        armed = null;
    }

    /** Sends one click and schedules the next. */
    private void click(long now, boolean onEntity) {
        // Block Hit's chance is rolled for this click before the attack goes out, so its block is already up. Only for
        // a click that can hit someone: on the 1.8 side a block for every swing at air would slow your approach, and
        // the game would drop the first real click, made while the sword is still in use.
        if (onEntity) BlockHit.beforeAttackClick();
        if (!InputSim.click(mc.options.keyAttack)) {
            stop("bind attack");
            return;
        }
        rhythm.clicked(now);
    }
}
