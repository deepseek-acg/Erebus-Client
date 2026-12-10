package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Jump reset: when a hit knocks you back while you're on the ground, it presses jump on the tick the knockback lands,
 * the way players time a jump to take less of it. What takes the knockback off is the sprint jump: jumping while you
 * sprint pushes you 0.2 blocks a tick the way you face, and facing the attacker that cancels about half of a hit's
 * 0.4. A jump without that only lifts you higher and you fly further (measured: 2.13 blocks instead of 1.99), so
 * by default it only jumps when you're sprinting and facing into the knockback.
 *
 * <p>Real input only: the jump key is held for one tick and let go (unless you hold it yourself). The game handles
 * the knockback packet before the tick, so a jump pressed then goes out on that same tick; Delay can push it a tick
 * or two later, at random, for a less perfect rhythm.
 */
public final class JumpReset extends Module {
    private static JumpReset instance;

    private final NumberSetting chance;
    private final RangeSetting delay;
    private final BoolSetting playersOnly;
    private final BoolSetting onlyWhenHelps;
    private final NumberSetting minKnockback;
    /** The knockback the queued jump answers, to check you're facing into it. */
    private Vec3 lastKnock = Vec3.ZERO;

    /** Ticks until the jump is pressed, or -1 when no jump is queued. */
    private int dueIn = -1;
    /** Whether the jump key is down because of this module (let go of on the next tick). */
    private boolean pressed;
    private int jumps;
    private int attempts;

    public JumpReset() {
        super("Jump Reset", "Jumps the moment a hit knocks you back on the ground, the way players time a jump to take less knockback: "
                + "a sprint jump towards the attacker cancels about half of it. Real jump key presses, with an adjustable chance and "
                + "delay.", Category.COMBAT);
        chance = add(new NumberSetting("Chance", "Chance a knockback gets a jump reset.", 100, 0, 100, 5).unit("%"));
        delay = add(new RangeSetting("Delay", "Ticks after the knockback before the jump. 0 is the same tick, the strongest reset; "
                + "a random 0–1 looks less perfect but a late jump resets less.", 0, 0, 0, 3, 1).unit(" ticks"));
        playersOnly = add(new BoolSetting("Players only", "Only jump off hits from players (not mobs, explosions or arrows).", true));
        onlyWhenHelps = add(new BoolSetting("Only when it helps", "Only jump while you're sprinting forward and facing into the "
                + "knockback: the sprint jump's push towards where you face is what cancels it. Any other jump lifts you higher and "
                + "sends you further.", true));
        minKnockback = add(new NumberSetting("Min knockback", "Ignore pushes weaker than this (blocks per tick, sideways): a nudge from "
                + "walking into someone isn't a hit.", 0.15, 0.05, 1, 0.05));
        instance = this;
    }

    /** Called by the knockback mixin when the server sets your motion (before the tick that applies it). */
    public static void knocked(Vec3 motion) {
        JumpReset m = instance;
        if (m == null || !m.isEnabled() || mc.player == null) return;
        if (motion.horizontalDistance() < m.minKnockback.get()) return; // not a hit's knockback
        if (!mc.player.onGround()) return; // a reset starts from the ground
        m.attempts++;
        m.lastKnock = motion;
        if (ThreadLocalRandom.current().nextDouble() * 100 >= m.chance.get()) return;
        int lo = m.delay.lowInt(), hi = m.delay.highInt();
        m.dueIn = Jitter.ticks(lo + (hi > lo ? ThreadLocalRandom.current().nextInt(hi - lo + 1) : 0));
    }

    @Override
    protected void onEnable() {
        dueIn = -1;
        pressed = false;
        jumps = 0;
        attempts = 0;
    }

    @Override
    protected void onDisable() {
        release();
        dueIn = -1;
    }

    @Override
    public String suffix() {
        return attempts == 0 ? null : jumps + "/" + attempts;
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            dueIn = -1;
            pressed = false;
            return;
        }
        if (pressed) { // held for its one tick: let go
            release();
            return;
        }
        if (dueIn < 0) return;
        if (dueIn > 0) {
            dueIn--;
            return;
        }
        dueIn = -1;
        if (!canJump()) return;
        mc.options.keyJump.setDown(true); // the game jumps on this tick's movement step
        pressed = true;
        jumps++;
    }

    /** Whether a jump now is a reset: on the ground, in game, after the right kind of hit. */
    private boolean canJump() {
        if (mc.screen != null || Freecam.active() != null) return false;
        if (!mc.player.onGround() || mc.player.isInWater() || mc.player.isInLava() || mc.player.onClimbable()) return false;
        if (mc.player.isPassenger() || mc.player.getAbilities().flying) return false;
        if (onlyWhenHelps.get()) {
            if (!mc.player.isSprinting() || !mc.options.keyUp.isDown()) return false; // no sprint jump, no push back
            // facing into the knockback: the push goes where you look, so it has to point against the hit
            Vec3 look = mc.player.getViewVector(1f);
            double kx = lastKnock.x, kz = lastKnock.z, kl = Math.hypot(kx, kz), ll = Math.hypot(look.x, look.z);
            if (kl < 1e-6 || ll < 1e-6 || -(look.x * kx + look.z * kz) / (kl * ll) < 0.5) return false; // within 60 degrees
        }
        if (playersOnly.get()) {
            DamageSource src = mc.player.getLastDamageSource();
            if (mc.player.hurtTime <= 0 || src == null || !(src.getEntity() instanceof Player p) || p == mc.player) return false;
        }
        return true;
    }

    /** Lets go of the jump key, unless you're holding it yourself. */
    private void release() {
        if (!pressed) return;
        pressed = false;
        if (mc.screen == null) mc.options.keyJump.setDown(InputSim.heldPhysically(mc.options.keyJump));
    }
}
