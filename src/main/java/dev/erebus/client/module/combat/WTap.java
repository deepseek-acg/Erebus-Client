package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.NumberSetting;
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
 * by more hits. The timing is real input, adjusted with Gaussian jitter: the delay after the hit and the time W is
 * held up are each given one standard deviation of noise, and the tap only takes effect on game ticks. If you let go
 * of W while it taps, it doesn't press it back; turning it off puts W back if you're still holding it.
 */
public final class WTap extends Module {
    private static WTap instance;

    private final NumberSetting tapDelay;
    private final NumberSetting tapHold;
    private final NumberSetting jitter;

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
    /**
     * When the current step's next action is due, in {@link System#nanoTime()} terms. While {@link Phase#RESTORING}
     * it holds the lift time of a tap that a hit queued meanwhile, or 0 if no tap is queued; it is always 0 when the
     * restore starts.
     */
    private long dueAt;
    /** Pre-ticks left to put the sprint back after the tap. */
    private int restoreTicks;

    public WTap() {
        super("W Tap", "Taps W after your hit to reset your sprint, the way you would by lifting and pressing W again, so "
                + "your next hit has a sprinting hit's knockback. It restarts the sprint after the tap. Adjustable timing "
                + "with Gaussian jitter; only while sprinting, holding forward and on the ground.", Category.COMBAT);
        group("Timing");
        tapDelay = add(new NumberSetting("Tap delay", "How long after your hit before W is released. Timings take effect on game "
                + "ticks, so they are rounded up to the next 50 ms.", 100, 0, 500, 5).unit(" ms"));
        tapHold = add(new NumberSetting("Tap hold", "How long W is held up, which resets your sprint. Rounded up to the next "
                + "game tick.", 50, 10, 200, 5).unit(" ms"));
        jitter = add(new NumberSetting("Jitter", "Gaussian timing noise: one standard deviation is added to the delay and the "
                + "hold, so taps don't all land on the same tick.", 15, 0, 100, 1).unit(" ms"));
        instance = this;
    }

    /**
     * Called by the attack mixin for every entity attack the game makes (a real left click, Trigger Bot's click or
     * Auto Clicker's): a grounded sprinting hit schedules a tap.
     */
    public static void attacked(Player player, Entity target) {
        WTap m = instance;
        if (m == null || !m.isEnabled() || player != mc.player || !(target instanceof LivingEntity)) return;
        if (!m.ready() || !m.canLift()) return; // only a grounded sprint with W held
        // only a full hit's knockback is what a tap resets for: Auto Clicker's spam clicks would otherwise tap W
        // every few ticks and just slow you down (this runs before the hit resets the charge)
        if (player.getAttackStrengthScale(0.5f) <= 0.9f) return;
        switch (m.phase) {
            case PENDING, TAPPING -> {
                return; // a tap is already on its way: more hits must not postpone it
            }
            case RESTORING -> {
                if (m.dueAt != 0) return; // a tap is already queued behind the restore
            }
            case IDLE -> m.phase = Phase.PENDING;
        }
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
            case TAPPING -> "tap";
            case RESTORING -> dueAt == 0 ? null : "queued"; // a hit has queued the next tap already
        };
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || !ready()) {
            cancel(); // a screen or Freecam: don't leave W up
            return;
        }
        long now = System.nanoTime();
        switch (phase) {
            case IDLE -> {
            }
            case PENDING -> pending(now);
            case TAPPING -> tapping(now);
            case RESTORING -> restoring(now);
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
        dueAt = now + roll(tapHold.get(), 10);
        restoreTicks = 0; // the lift ends any restore: a sprint can't be put back while W is up
        releaseSprint();
        mc.options.keyUp.setDown(false);
    }

    /** Holds W up for the tap, then presses it again and starts putting the sprint back. */
    private void tapping(long now) {
        if (!mc.player.onGround() || !InputSim.heldPhysically(mc.options.keyUp)) {
            cancel(); // jumped or let go of W: don't leave it up
            return;
        }
        if (now < dueAt) return;
        mc.options.keyUp.setDown(true);
        dueAt = 0; // the press deadline is done: no tap is queued until a hit sets one during the restore
        phase = Phase.RESTORING;
        restoreTicks = 2;
    }

    /**
     * Puts the sprint back for a couple of pre-ticks after W is pressed again: this also covers a double-tap
     * sprint with no sprint key held. A tap that a hit queued meanwhile goes up at its own delay; if the restore
     * finishes first, it carries on as {@link Phase#PENDING}.
     */
    private void restoring(long now) {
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
        if (restoreTicks <= 0) releaseSprint();
        if (dueAt != 0) {
            if (!canLift()) {
                dueAt = 0; // the queued tap no longer makes sense; a restore still under way carries on
            } else if (now >= dueAt) {
                lift(now);
                return;
            }
        }
        if (restoreTicks <= 0) phase = dueAt == 0 ? Phase.IDLE : Phase.PENDING;
    }

    /** Whether the tap still makes sense: on the ground, sprinting and holding W. */
    private boolean canLift() {
        return mc.player.onGround() && mc.player.isSprinting() && InputSim.heldPhysically(mc.options.keyUp);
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
        mc.options.keySprint.setDown(InputSim.heldPhysically(mc.options.keySprint));
    }

    /** Back to doing nothing, without touching W. */
    private void reset() {
        phase = Phase.IDLE;
        dueAt = 0;
        restoreTicks = 0;
    }

    /** Drops whatever the tap was doing and, if W is up, puts it back when you're still holding it. */
    private void cancel() {
        boolean wasTapping = phase == Phase.TAPPING;
        releaseSprint();
        reset();
        if (wasTapping && mc.player != null && mc.screen == null && InputSim.heldPhysically(mc.options.keyUp)) {
            mc.options.keyUp.setDown(true);
        }
    }

    /** A timing in nanoseconds: the setting plus one standard deviation of Gaussian jitter, or at least {@code min} ms. */
    private long roll(double base, double min) {
        double ms = base + ThreadLocalRandom.current().nextGaussian() * jitter.get();
        ms = Math.max(min, Math.min(1_000, ms));
        return (long) (ms * 1_000_000L);
    }
}
