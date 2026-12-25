package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.combat.legacy.ComboPlan;
import dev.erebus.client.module.combat.legacy.LegacyHitMemory;
import dev.erebus.client.module.movement.AutoSprint;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Keeps a 1.8 combo going. Your sprint hit stops your sprint, and running on into someone you have just knocked back
 * puts you inside their reach before your next hit counts. After each hit that counts this lets go of W for a moment,
 * steps back or sneaks, for as long as they are nearer than Keep away, and has you sprinting again in time for the next
 * hit ({@link ComboPlan#tapOver}).
 *
 * <p>Only while you hold W yourself, and it only ever takes away from what you hold: let go of W and it is done. It never
 * steps back where there is no ground behind you. With Auto Block's sword up it leaves the keys alone, as blocking
 * slows you down already, and puts the sprint back after it.
 */
public final class LegacyCombo extends LegacyModule {
    /** Nearer than this, By distance steps back instead of only letting go of W. */
    private static final double CLOSE = 2.0;
    /** How far behind you there has to be ground for a step back, and how deep it may be (blocks). */
    private static final double BEHIND = 1.0, DROP = 2.0;

    private enum Phase { IDLE, WAITING, TAPPING, SPRINTING }

    private final ModeSetting with;
    private final RangeSetting delay;
    private final RangeSetting length;
    private final NumberSetting keep;

    private Phase phase = Phase.IDLE;
    private int left, held, min, max;
    private LivingEntity target;
    /** The keys this module is holding down or up. */
    private boolean forward, back, sneak, sprint;

    public LegacyCombo() {
        super("Sprint Reset", "Resets your sprint after your hits by tapping W, S or sneak, so you deal more "
                + "knockback and keep your opponent at the edge of your reach.");
        with = add(new ModeSetting("Tap", "W: let go of W. S: step back. Sneak: sneak for a moment. By distance: step "
                + "back if they're very close, otherwise let go of W.",
                "By distance", "By distance", "W", "S", "Sneak"));
        delay = add(new RangeSetting("Delay", "Ticks between the hit and the tap.", 0, 1, 0, 5, 1).unit(" ticks"));
        length = add(new RangeSetting("Length", "How long to tap for. Goes up to the high end while they're closer "
                + "than Keep away.", 1, 5, 1, 8, 1).unit(" ticks"));
        keep = add(new NumberSetting("Keep away",
                "How far away you want to keep them. Your reach is 3 blocks.", 2.6, 0, 3, 0.1).unit(" blocks"));
        advanced("Keep away");
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Combo"};
    }

    @Override
    protected void onEnable() {
        phase = Phase.IDLE;
    }

    @Override
    protected void onDisable() {
        stop();
    }

    @Override
    public String suffix() {
        return phase != Phase.TAPPING ? null : back ? "step back" : sneak ? "sneak" : "tap";
    }

    @Override
    protected void onHit(LivingEntity le, boolean counts) {
        if (!counts || phase == Phase.TAPPING || !able()) return;
        stopSprint();
        target = le;
        left = Jitter.ticks(roll(delay));
        phase = Phase.WAITING;
    }

    /** Whether W may be worked now: you hold it, and no module that needs the movement keys has them. */
    private boolean able() {
        return playing() && handsTaken() == null && !BlockClutch.holdsMovementKeys()
                && InputSim.heldPhysically(mc.options.keyUp);
    }

    @Override
    public void onPreTick() {
        if (phase == Phase.IDLE) return;
        if (!able() || target == null || target.isRemoved()) {
            stop();
            return;
        }
        switch (phase) {
            case WAITING -> {
                if (SwordBlock.up()) return;
                if (left-- <= 0) tap();
            }
            case TAPPING -> {
                held++;
                if (ComboPlan.tapOver(held, min, max, gap(target), keep.get(), LegacyHitMemory.ticksToOpen(target))) {
                    release();
                    startSprint();
                } else {
                    if (back && !groundBehind()) {
                        back = false;
                        InputSim.handBack(mc.options.keyDown);
                    }
                    holdKeys();
                }
            }
            case SPRINTING -> {
                if (SwordBlock.up()) return;
                if (mc.player.isSprinting() || --left <= 0) stop();
            }
            default -> {
            }
        }
    }

    private void tap() {
        min = length.lowInt();
        max = Math.max(min, Jitter.ticks(length.highInt()));
        held = 0;
        double gap = gap(target);
        // the hit has to be there still: one that never landed pushed nobody away
        if (ComboPlan.tapOver(0, min, max, gap, keep.get(), LegacyHitMemory.ticksToOpen(target))) {
            startSprint();
            return;
        }
        phase = Phase.TAPPING;
        sneak = with.is("Sneak");
        forward = !sneak;
        back = (with.is("S") || with.is("By distance") && gap < CLOSE) && mc.player.onGround() && groundBehind();
        holdKeys();
    }

    /** Every tick of the tap: the W you hold repeats like any held key, and each repeat presses it again. */
    private void holdKeys() {
        if (sneak) InputSim.sneak(true);
        if (forward) InputSim.setKey(mc.options.keyUp, false);
        if (back) InputSim.setKey(mc.options.keyDown, true);
    }

    /** Presses sprint for a few ticks, for players who sprint by double-tapping W: the game starts it by its own rules. */
    private void startSprint() {
        phase = Phase.SPRINTING;
        left = 3;
        if (mc.options.toggleSprint().get()) return; // the game keeps that one on by itself
        sprint = true;
        mc.options.keySprint.setDown(true);
    }

    private void stopSprint() {
        if (!sprint) return;
        sprint = false;
        if (!AutoSprint.holding()) InputSim.handBack(mc.options.keySprint); // it holds the same key: leave it down
    }

    /** Gives the movement keys back as you hold them. */
    private void release() {
        if (forward) giveBack(mc.options.keyUp);
        if (back) giveBack(mc.options.keyDown);
        if (sneak) InputSim.sneak(InputSim.sneakHeldPhysically());
        forward = back = sneak = false;
    }

    /** Block Clutch hands the movement keys back itself while it has them. */
    private static void giveBack(KeyMapping key) {
        if (!BlockClutch.holdsMovementKeys()) InputSim.handBack(key);
    }

    private void stop() {
        release();
        stopSprint();
        target = null;
        phase = Phase.IDLE;
    }

    /** Whether there is ground to step back onto: never off a bridge. */
    private static boolean groundBehind() {
        Vec3 look = mc.player.getViewVector(1f);
        double len = Math.hypot(look.x, look.z);
        if (len < 1e-3) return false;
        AABB there = mc.player.getBoundingBox().move(-look.x / len * BEHIND, 0, -look.z / len * BEHIND)
                .expandTowards(0, -DROP, 0);
        return !mc.level.noCollision(mc.player, there);
    }

    private static int roll(RangeSetting range) {
        return range.lowInt() + ThreadLocalRandom.current().nextInt(range.highInt() - range.lowInt() + 1);
    }
}
