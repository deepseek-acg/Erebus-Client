package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.legacy.LegacyCombat;
import dev.erebus.client.module.combat.legacy.LegacyHitMemory;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.Ping;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Resets your sprint after a hit with a W tap: the forward key is released for a moment and pressed again, as if you
 * lifted and re-pressed W, so the next hit carries a sprinting hit's knockback. Only while you're sprinting, holding
 * forward and on the ground; attacks in the air don't tap.
 *
 * <p>A tap moves the module through one {@link Phase} at a time: a hit queues it, W goes up after the delay, down
 * again after the hold, and the sprint is put back for a couple of ticks. A tap already on its way is not postponed
 * by more hits, and the next one only rolls once it has finished. On the modern side Tap chance decides whether a hit
 * taps at all: a person doesn't reset their sprint on every click, and each tap costs a moment of movement. On the
 * legacy (1.8) side every grounded sprint hit that can land taps: a 1.8 sprint hit stops your sprint, and a missed reset costs
 * the next hit's knockback. A normal hit into a hurt window that is still running when the click arrives is ignored and
 * does not reset the sprint, so that hit is skipped; a window from fire or someone else still taps. A crit there is
 * stronger and taps, unless your last hit in the window was also a crit. The timing is real input, adjusted with Gaussian
 * jitter: the delay after the hit and the time W is held up are each given one standard deviation of noise, and the
 * tap only takes effect on game ticks. If you let go of W while it taps, it doesn't press it back; turning it off puts
 * W back if you're still holding it.
 *
 * <p>With S tap on, a tap can press S as well as lifting W: you step back for a moment instead of only slowing, which
 * resets the sprint the same way and opens a gap after the hit, so their reply has to close it first. S taps go to
 * hits on someone closer than S tap within, at S tap chance; the rest are W taps.
 */
public final class WTap extends Module {
    private static WTap instance;

    private final NumberSetting tapChance;
    private final NumberSetting tapDelay;
    private final NumberSetting tapHold;
    private final NumberSetting jitter;
    private final BoolSetting sTap;
    private final NumberSetting sHold;
    private final NumberSetting sChance;
    private final NumberSetting sRange;
    private final BoolSetting sTrades;
    /** Who the hit that queued the tap was on, and how far (eyes to hitbox) they were then. */
    private LivingEntity tapTarget;
    private double hitDistance;
    /** The last tick a player hurt you, by your own tick count, for Only in trades. */
    private int lastHurtByPlayer = -1000;
    private int ownTicks;
    /** Whether the tap under way presses S (so S has to be let go when it ends). */
    private boolean sActive;

    /** The one thing the tap is doing at a time. */
    private enum Phase {
        /** Nothing to do: the next grounded sprinting hit queues a tap. */
        IDLE,
        /** A hit queued a tap; W goes up when the delay is over. */
        PENDING,
        /** W is up for the tap; it goes back down when the hold is over. */
        TAPPING,
        /** W is back down; the sprint is put back for the next couple of pre-ticks. */
        RESTORING
    }

    private Phase phase = Phase.IDLE;
    /** When the current step's next action is due, in {@link System#nanoTime()} terms; 0 while nothing is queued. */
    private long dueAt;
    /** Pre-ticks left to put the sprint back after the tap. */
    private int restoreTicks;

    public WTap() {
        super("W Tap", "Taps W after your hit to reset your sprint, the way you would by lifting and pressing W again, so "
                + "your next hit has a sprinting hit's knockback. On the modern side a chance decides whether a hit taps; on "
                + "the 1.8 side every grounded sprint hit that can land taps. It restarts the sprint after the tap. Optional S tap steps back instead for close hits. Adjustable "
                + "timing with Gaussian jitter; only while sprinting, holding forward and on the ground.", Category.COMBAT);
        group("Timing");
        tapChance = add(new NumberSetting("Tap chance", "Chance that a hit taps at all on the modern side. Tapping on every click "
                + "looks like a machine and costs you a moment of movement each time; a chance leaves some hits to your own key press "
                + "or Auto Sprint. On the 1.8 side this is hidden and ignored: every grounded sprint hit that can land taps, because a "
                + "missed sprint reset costs the next hit's knockback. A normal hit into an equal hurt window you opened is "
                + "ignored and skipped; one from fire or someone else still taps.",
                60, 0, 100, 5).unit("%").visibleWhen(() -> !LegacyMode.active()));
        tapDelay = add(new NumberSetting("Tap delay", "How long after your hit before W is released. Timings take effect on game "
                + "ticks, so they are rounded up to the next 50 ms.", 100, 0, 500, 5).unit(" ms"));
        tapHold = add(new NumberSetting("Tap hold", "How long W is held up, which resets your sprint. Rounded up to the next "
                + "game tick.", 50, 10, 200, 5).unit(" ms"));
        jitter = add(new NumberSetting("Jitter", "Gaussian timing noise: one standard deviation is added to the delay and the "
                + "hold, so taps don't all land on the same tick.", 15, 0, 100, 1).unit(" ms"));
        group("S tap");
        sTap = add(new BoolSetting("S tap", "Press S as well as lifting W for the tap: you step back for a moment instead of only "
                + "slowing, which resets the sprint the same way and opens a gap their reply has to close.", false));
        sHold = add(new NumberSetting("S hold", "How long S is held for an S tap (W stays up for as long). Rounded up to the next game "
                + "tick; longer steps back further.", 70, 20, 300, 5).unit(" ms").visibleWhen(sTap::get));
        sChance = add(new NumberSetting("S tap chance", "Chance a tap is an S tap; the rest are W taps.", 100, 0, 100, 5).unit("%")
                .visibleWhen(sTap::get));
        sRange = add(new NumberSetting("S tap within", "Only S tap a hit on someone at most this far away (from your eyes to their "
                + "hitbox): up close a step back gives you room, further out it would only take you out of reach.", 2.6, 0.5, 6, 0.1)
                .unit(" blocks").visibleWhen(sTap::get));
        sTrades = add(new BoolSetting("Only in trades", "Only S tap when they've hit you in the last second: in a trade a step back "
                + "makes their next swing whiff, while you're comboing them a W tap keeps you on them.", true).visibleWhen(sTap::get));
        instance = this;
    }

    /**
     * Called by the attack mixin for every entity attack the game makes (a real left click, Trigger Bot's click or
     * Auto Clicker's): a grounded sprinting hit schedules a tap.
     */
    public static void attacked(Player player, Entity target) {
        WTap m = instance;
        if (m == null || !m.isEnabled() || player != mc.player || !(target instanceof LivingEntity)) return;
        // only a grounded sprint hit with W held (this runs before the hit, while the sprint is still on)
        if (!m.ready() || !m.canLift() || !mc.player.isSprinting()) return;
        // only a full hit's knockback is what a tap resets for: Auto Clicker's spam clicks would otherwise tap W
        // every few ticks and just slow you down (this runs before the hit resets the charge). A 1.8 server has no
        // charge at all, so this always passes there; the hurt-window check below decides whether the hit lands.
        if (LegacyMode.charge(player) <= 0.9f) return;
        // one tap at a time: a tap on its way is never postponed, and the next roll only happens once it has finished,
        // so the chance sets the real tap rate and not just how many clicks start one
        if (m.phase != Phase.IDLE) return;
        if (LegacyMode.active()) {
            LivingEntity le = (LivingEntity) target;
            LegacyHitMemory.Last own = LegacyHitMemory.ownWindow(le);
            // 1.8: only a hit that lands resets the sprint; a hit into your own equal window is ignored
            if (!LegacyCombat.tapsAfterHit(true, le.hurtTime, LegacyCombat.pingTicks(Ping.lowMs()), HitSelect.critNow(),
                    own != null, own != null && own.crit())) return;
        } else if (m.tapChance.get() < 100 && ThreadLocalRandom.current().nextDouble() * 100 >= m.tapChance.get()) {
            // not every hit taps: no hand resets a sprint on every click, and each tap costs a moment of movement
            return;
        }
        m.phase = Phase.PENDING;
        m.hitDistance = Math.sqrt(target.getBoundingBox().distanceToSqr(player.getEyePosition()));
        m.tapTarget = (LivingEntity) target;
        m.dueAt = System.nanoTime() + m.roll(m.tapDelay.get(), 0);
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        cancel();
    }

    @Override
    public String suffix() {
        return switch (phase) {
            case IDLE -> null;
            case PENDING -> "queued";
            case TAPPING -> sActive ? "s tap" : "tap";
            case RESTORING -> null; // the next tap only rolls once the sprint is back
        };
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || !ready()) {
            cancel(); // a screen or Freecam: don't leave W up
            return;
        }
        ownTicks++;
        if (mc.player.hurtTime > 0 && mc.player.getLastDamageSource() != null
                && mc.player.getLastDamageSource().getEntity() instanceof Player p && p != mc.player) lastHurtByPlayer = ownTicks;
        long now = System.nanoTime();
        switch (phase) {
            case IDLE -> {
            }
            case PENDING -> pending(now);
            case TAPPING -> tapping(now);
            case RESTORING -> restoring();
        }
    }

    /** Waits out the tap delay, then lifts W if the tap still makes sense. */
    private void pending(long now) {
        if (!canLift()) {
            cancel(); // no sprint, no W, or jumped: the tap no longer makes sense
            return;
        }
        if (now < dueAt) return;
        lift(now);
    }

    /** The tap itself: W goes up, and the sprint stops with it. */
    private void lift(long now) {
        phase = Phase.TAPPING;
        sActive = sTap.get() && distanceNow() <= sRange.get() && (!sTrades.get() || ownTicks - lastHurtByPlayer <= 20)
                && ThreadLocalRandom.current().nextDouble() * 100 < sChance.get();
        dueAt = now + roll(sActive ? sHold.get() : tapHold.get(), 10);
        releaseSprint();
        mc.options.keyUp.setDown(false);
        if (sActive) mc.options.keyDown.setDown(true); // the step back
    }

    /**
     * How far the opponent is now, from your eyes to their hitbox: the tap goes up a little after the hit, when the
     * knockback has already pushed them back, so that's the distance a step back changes. The hit's distance if
     * they're gone.
     */
    private double distanceNow() {
        LivingEntity t = tapTarget;
        if (t == null || !t.isAlive() || t.level() != mc.level) return hitDistance;
        return Math.sqrt(t.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    /** Lets go of S after an S tap, unless you're holding it yourself. */
    private void releaseS() {
        if (!sActive) return;
        sActive = false;
        mc.options.keyDown.setDown(InputSim.heldPhysically(mc.options.keyDown));
    }

    /** Holds W up for the tap, then presses it again and starts putting the sprint back. */
    private void tapping(long now) {
        if (!mc.player.onGround() || !InputSim.heldPhysically(mc.options.keyUp)) {
            cancel(); // jumped or let go of W: don't leave it up
            return;
        }
        if (now < dueAt) return;
        releaseS();
        mc.options.keyUp.setDown(true);
        dueAt = 0; // the press deadline is done: the next tap starts after the restore, from idle
        phase = Phase.RESTORING;
        restoreTicks = 2;
    }

    /**
     * Puts the sprint back for a couple of pre-ticks after W is pressed again: this also covers a double-tap
     * sprint with no sprint key held. When it's done the module is idle again and the next attack can roll a tap.
     */
    private void restoring() {
        if (mc.player.onGround() && InputSim.heldPhysically(mc.options.keyUp) && canResumeSprint()
                && !mc.options.toggleSprint().get()) {
            // the sprint key, not the sprint flag: the game starts the sprint itself, with its own checks (a wall in
            // front, moving too slowly). With toggle sprint the game keeps the sprint key's state already.
            mc.options.keySprint.setDown(true);
            sprintPressed = true;
            restoreTicks--;
        } else {
            restoreTicks = 0;
        }
        if (restoreTicks <= 0) {
            releaseSprint();
            phase = Phase.IDLE;
        }
    }

    /**
     * Whether the tap still makes sense: on the ground and holding W. Not whether you're sprinting: the sprint hit that
     * queued the tap stops the sprint itself (the game does that on the client as the hit lands), so asking for it
     * here dropped every tap before it went up.
     */
    private boolean canLift() {
        return mc.player.onGround() && InputSim.heldPhysically(mc.options.keyUp);
    }

    /** The game's own conditions for starting a sprint, so a tap never forces one where the game would refuse it. */
    private boolean canResumeSprint() {
        Player p = mc.player;
        return !p.isCrouching() && !p.isUsingItem() && !p.isMobilityRestricted() && !p.isPassenger()
                && !p.isInWater() && !p.isFallFlying()
                && (p.getAbilities().mayfly || p.getFoodData().getFoodLevel() > 6);
    }

    /** Whether the hands and the screen allow W to be tapped right now. */
    private boolean ready() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        if (mc.player == null || mc.player.isSpectator() || mc.player.isDeadOrDying()) return false;
        return Freecam.active() == null;
    }

    /** Whether the restore is holding the sprint key down. */
    private boolean sprintPressed;

    /** Lets go of the sprint key the restore pressed, unless you're holding it yourself. */
    private void releaseSprint() {
        if (!sprintPressed) return;
        sprintPressed = false;
        // Auto Sprint holds the key too: leave it down for it
        if (dev.erebus.client.module.movement.AutoSprint.holding()) return;
        mc.options.keySprint.setDown(InputSim.heldPhysically(mc.options.keySprint));
    }

    /** Back to doing nothing, without touching W. */
    private void reset() {
        tapTarget = null;
        phase = Phase.IDLE;
        dueAt = 0;
        restoreTicks = 0;
    }

    /** Drops whatever the tap was doing and, if W is up, puts it back when you're still holding it. */
    private void cancel() {
        boolean wasTapping = phase == Phase.TAPPING;
        if (mc.player != null && mc.screen == null) releaseS();
        else sActive = false; // a screen has let go of every key already
        releaseSprint();
        reset();
        if (wasTapping && mc.player != null && mc.screen == null && InputSim.heldPhysically(mc.options.keyUp)) {
            mc.options.keyUp.setDown(true);
        }
    }

    /** A timing in nanoseconds: the setting plus one standard deviation of Gaussian jitter, or at least {@code min} ms. */
    private long roll(double base, double min) {
        // the client-wide sub-tick jitter on the set time, then this module's own on top
        double ms = Jitter.ms(base) + ThreadLocalRandom.current().nextGaussian() * jitter.get();
        ms = Math.max(min, Math.min(1_000, ms));
        return (long) (ms * 1_000_000L);
    }
}
