package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.combat.legacy.KnockPlan;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Takes less knockback in a 1.8 fight, in place of Jump Reset. A sprint jump pushes you 0.2 blocks a tick the way you
 * look, so one made on the tick a hit's knockback arrives, facing the opponent, cancels about half of its 0.4. The game
 * handles the knockback before the tick, so a jump pressed then goes out on that very tick.
 *
 * <p>In a 1.8 combo the next hit often catches you off the ground, where no jump is possible. With Jump when you land on,
 * the jump comes on the tick you touch down instead, which stops the slide back and closes the gap again.
 *
 * <p>Only while you sprint into it: any other jump sends you further. Real input: the jump key, for one tick.
 */
public final class LegacyKnockback extends LegacyModule {
    /** The weakest push that counts as a hit's knockback (blocks a tick). */
    private static final double WEAKEST = 0.15;
    /** How long a jump waits for you to land: a hit's own arc takes about ten ticks. */
    private static final int LAND_WITHIN = 12;

    private final NumberSetting chance;
    private final RangeSetting delay;
    private final BoolSetting landing;

    private Vec3 knock = Vec3.ZERO;
    /** Ticks until the jump, or -1 for none; ticks left to wait for the ground; whether the key is down for a jump. */
    private int dueIn = -1, landWait;
    private boolean pressed;
    private int jumps, hits;

    public LegacyKnockback() {
        super("Velocity", "Reduces the knockback you take by jumping as you get hit. Works while you sprint at your "
                + "opponent, and only presses jump, so your packets aren't touched.");
        chance = add(new NumberSetting("Chance", "Chance to jump for a hit.", 100, 0, 100, 5).unit("%"));
        delay = add(new RangeSetting("Delay", "Ticks after the knockback before jumping. 0 takes off the most.", 0, 0, 0,
                3, 1).unit(" ticks"));
        landing = add(new BoolSetting("Jump when you land", "If the hit caught you in the air, jump on the tick you touch "
                + "down.", true));
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Knockback"};
    }

    @Override
    protected void onEnable() {
        dueIn = -1;
        landWait = 0;
        jumps = hits = 0;
    }

    @Override
    protected void onDisable() {
        release();
        dueIn = -1;
        landWait = 0;
    }

    @Override
    public String suffix() {
        return hits == 0 ? null : jumps + "/" + hits;
    }

    @Override
    protected void onKnock(Vec3 motion) {
        if (motion.horizontalDistance() < WEAKEST) return;
        dueIn = -1;
        landWait = 0;
        hits++;
        if (ThreadLocalRandom.current().nextDouble() * 100 >= chance.get()) return;
        knock = motion;
        if (mc.player.onGround()) {
            int span = delay.highInt() - delay.lowInt();
            dueIn = Jitter.ticks(delay.lowInt() + ThreadLocalRandom.current().nextInt(span + 1));
        } else if (landing.get()) {
            landWait = LAND_WITHIN;
        }
    }

    @Override
    public void onPreTick() {
        if (pressed) {
            release();
            return;
        }
        if (dueIn < 0 && landWait <= 0) return;
        if (!playing()) {
            dueIn = -1;
            landWait = 0;
            return;
        }
        if (dueIn > 0) {
            dueIn--;
            return;
        }
        if (dueIn < 0) {
            landWait--;
            if (!mc.player.onGround()) return;
            landWait = 0;
        }
        dueIn = -1;
        if (!helps()) return;
        InputSim.setKey(mc.options.keyJump, true);
        pressed = true;
        jumps++;
    }

    /** Whether a jump now works against the knockback: from the ground, after a player's hit, sprinting into it. */
    private boolean helps() {
        if (handsTaken() != null || BlockClutch.holdsMovementKeys()) return false;
        if (!mc.player.onGround() || mc.player.isInWater() || mc.player.isInLava() || mc.player.onClimbable()
                || mc.player.isPassenger() || mc.player.getAbilities().flying) return false;
        if (!mc.player.isSprinting() || !mc.options.keyUp.isDown()) return false;
        if (!hurtByPlayerWithin(LAND_WITHIN)) return false;
        Vec3 look = mc.player.getViewVector(1f);
        return KnockPlan.facingInto(look.x, look.z, knock.x, knock.z);
    }

    private void release() {
        if (!pressed) return;
        pressed = false;
        InputSim.handBack(mc.options.keyJump);
    }
}
