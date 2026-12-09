package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Jumps on the tick before your own wind charge bursts. A wind charge's blast pushes you up, and the jump is a push of
 * its own: pressing jump as the blast lands puts both into the same launch, which is several blocks more height than
 * the charge alone (the trick every mace PvP guide starts with).
 *
 * <p>A wind charge flies in a straight line and never decays ({@code AbstractWindCharge.getInertia} is 1), but it does
 * gain speed every tick: {@code AbstractHurtingProjectile.applyInertia} adds its acceleration power along the flight
 * before it moves. It bursts where it hits a block, so each tick the module casts its line of flight ahead and counts
 * the accelerating steps to it, which knows the spot and the tick of the burst before it happens; then it presses the
 * jump key for one tick before it. The jump has to come first: jumping after the blast would overwrite the charge's push
 * with a plain jump.
 *
 * <p>Real jump key presses only, held for the tick the way a player taps it, and let go unless you are holding the key
 * yourself. It only jumps from the ground, where a jump adds anything at all, and never for a burst above you, which
 * would push you down.
 */
public final class WindJump extends Module {
    private final NumberSetting timing;
    private final NumberSetting distance;
    private final BoolSetting belowOnly;
    private final BoolSetting ownCharges;

    /** The charge the queued jump is for, so one charge is only jumped for once (-1 for none). */
    private int chargeId = -1;
    /** Ticks until the jump is pressed, or -1 when none is queued. */
    private int dueIn = -1;
    /** Whether the jump key is down because of this module (let go of on the next tick). */
    private boolean pressed;
    private int jumps;
    private String why;

    public WindJump() {
        super("Wind Jump", "Jumps on the tick before your own wind charge bursts, so the jump and the blast launch you "
                + "together: several blocks more height than the charge alone. It follows the charge's flight to know where "
                + "and when it will burst, and jumps one tick early; real jump key presses, only from the ground and only for "
                + "a burst at your feet.", Category.COMBAT);
        group("Jump");
        timing = add(new NumberSetting("Timing", "Ticks before the burst to jump. The jump has to be in before the blast "
                + "adds to it, so 1 (the tick before) is the height you want; 0 jumps on the bursting tick, which can land "
                + "after the push and lose it. Higher is earlier and safer, for a high ping.", 1, 0, 4, 1).unit(" ticks"));
        distance = add(new NumberSetting("Distance", "Only jump for a burst this close to you (blocks, from your hitbox to "
                + "the burst). A blast has to land at your feet to launch you, not on the other side of the fight.", 2, 0.5, 6, 0.5)
                .unit(" blocks"));
        belowOnly = add(new BoolSetting("Below only", "Only jump for a burst at or below your feet: one that goes off above "
                + "you pushes you down instead.", true));
        ownCharges = add(new BoolSetting("Own charges only", "Only jump for wind charges you threw. Off: another player's "
                + "charge at your feet gets the jump too.", true));
    }

    @Override
    public String modernOnly() {
        return "Wind charges are a 1.21 item: a 1.8 server has none to jump off.";
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        release();
        reset();
    }

    private void reset() {
        chargeId = -1;
        dueIn = -1;
        pressed = false;
        jumps = 0;
        why = null;
    }

    @Override
    public String suffix() {
        if (why != null) return why;
        return jumps == 0 ? null : jumps + (jumps == 1 ? " jump" : " jumps");
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            release();
            reset();
            return;
        }
        if (pressed) { // held for its one tick: let go
            release();
            return;
        }
        if (dueIn >= 0) {
            if (dueIn > 0) {
                dueIn--;
                return;
            }
            dueIn = -1;
            why = null;
            if (!canJump()) return; // landed or went into the air meanwhile: no jump to add
            press();
            return;
        }
        int lead = leadToBurst();
        if (lead < 0) {
            why = null;
            return;
        }
        // the charge bursts on its lead-th step, this tick counting as the first: the tick to jump is one before that
        // (the blast has to land on a jump that is already in the air), less the Timing lead.
        int at = lead - 1 - timing.intValue();
        if (at > 0) {
            dueIn = at - 1; // counted from the next tick
            why = String.format(Locale.ROOT, "jump in %d", at);
            return;
        }
        if (!canJump()) return;
        press();
    }

    /**
     * Ticks until the nearest charge of ours bursts next to us, or -1. The charge's line of flight is cast ahead to the
     * block it will hit and it bursts there, so the distance left, counted in the charge's own per-tick steps, is the tick.
     */
    private int leadToBurst() {
        AABB around = mc.player.getBoundingBox().inflate(12);
        int bestLead = -1;
        int bestId = -1;
        for (WindCharge c : mc.level.getEntitiesOfClass(WindCharge.class, around)) {
            if (c.getId() == chargeId) continue; // already jumped for this one
            if (ownCharges.get() && c.getOwner() != mc.player) continue;
            Vec3 v = c.getDeltaMovement();
            double speed = v.length();
            if (speed < 1e-4) continue;
            HitResult hit = mc.level.clip(new ClipContext(c.position(), c.position().add(v.scale(64)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c));
            if (hit.getType() == HitResult.Type.MISS) continue; // it never hits anything near enough to care about
            Vec3 burst = hit.getLocation();
            if (!launchesUs(burst)) continue;
            int lead = stepsTo(c.position().distanceTo(burst), speed, c.accelerationPower);
            if (bestLead < 0 || lead < bestLead) {
                bestLead = lead;
                bestId = c.getId();
            }
        }
        if (bestLead < 0) {
            chargeId = -1;
            return -1;
        }
        chargeId = bestId;
        return bestLead;
    }

    /**
     * How many ticks a charge takes to cover {@code distance}: each step is a little longer than the one before, because
     * the charge adds its acceleration power to its speed every tick before it moves (in air its inertia is 1, so only
     * that addition changes the speed). Counting the steps matters: the last step is where a jump timed by the starting
     * speed alone would land a tick after the blast, which is the push it was meant to add to.
     */
    private static int stepsTo(double distance, double speed, double acceleration) {
        double covered = 0;
        for (int steps = 1; steps <= 64; steps++) {
            covered += speed + acceleration * steps;
            if (covered >= distance) return steps;
        }
        return 64; // far outside the distance this module jumps for anyway
    }

    /** Whether a burst there would push us up: at our feet (or below, with Below only), inside the jump's distance. */
    private boolean launchesUs(Vec3 burst) {
        AABB box = mc.player.getBoundingBox();
        if (belowOnly.get() && burst.y > box.minY + 0.5) return false; // above us: it pushes us down
        return Math.sqrt(box.distanceToSqr(burst)) <= distance.get();
    }

    /** Whether a jump now is worth pressing: on the ground, in game, not swimming or climbing. */
    private boolean canJump() {
        if (mc.screen != null || Freecam.active() != null) return false;
        if (!mc.player.onGround() || mc.player.isInWater() || mc.player.isInLava() || mc.player.onClimbable()) return false;
        // throwing the charge is an item use: that is the point, so it is not a reason to hold back
        return !mc.player.isPassenger() && !mc.player.getAbilities().flying && !mc.player.isFallFlying();
    }

    private void press() {
        if (InputSim.heldPhysically(mc.options.keyJump)) {
            why = null;
            return; // the player is jumping themselves: leave their key alone
        }
        mc.options.keyJump.setDown(true); // the game jumps in this tick's movement step, before the blast lands
        pressed = true;
        jumps++;
        why = null;
    }

    /** Lets go of the jump key, unless you're holding it yourself. */
    private void release() {
        if (!pressed) return;
        pressed = false;
        if (mc.screen == null) mc.options.keyJump.setDown(InputSim.heldPhysically(mc.options.keyJump));
    }
}
