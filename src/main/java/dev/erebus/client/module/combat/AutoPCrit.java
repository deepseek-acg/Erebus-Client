package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * P-crits (punish crits): the opponent's hit knocks you into the air, and while you fall this clicks attack at them
 * for the 1.5x crit. The hit that knocks you up also stops your sprint on the server, so a client that still thinks
 * it is sprinting doesn't hold the p-crit up; a p-crit wants them close, and the module waits for your weapon to
 * charge, your crosshair to be on them and your fall to begin.
 *
 * <p>Real attack clicks only: it never aims, never turns the camera and never touches your sprint. A level or
 * downward knock-up, a hit that can't crit (water, climbing, blindness, riding or creative flight), a landed
 * player or a wait longer than 3 seconds gives that p-crit up; an elytra descent can still crit. The hit stops your
 * sprint on the server, so the client's own sprint flag doesn't hold the click up; a sprint that is still running on
 * the server is a normal hit. Chance decides per knock-up whether it tries; the game's own reach still limits the
 * click.
 */
public final class AutoPCrit extends Module {
    private static AutoPCrit instance;

    /** Attack charge that clears the game's 0.9 crit gate (the module's full hit, at near-full damage). */
    private static final float CHARGED = 0.95f;
    /** Nanoseconds a knock-up is given to turn into a p-crit before it is dropped (3 s). */
    private static final long MAX_WAIT = 3_000_000_000L;

    private final NumberSetting chance;
    private final NumberSetting maxDistance;
    private final BoolSetting weaponsOnly;

    /** Whether this knock-up passed its chance roll and is waiting for the falling, charged crit. */
    private boolean armed;
    /** Whether the knock-up has actually carried the player off the ground yet. */
    private boolean airborne;
    private long armedAt;
    /** The hands are held until the end of the tick the click went out in, so the other click modules stand down. */
    private boolean clicked;

    public AutoPCrit() {
        super("Auto P Crit", "P-crits the opponent after their hit knocks you into the air: while you fall with a charged weapon "
                + "and your crosshair on them, it clicks attack for the 1.5x crit. Real attack clicks only; it never aims or "
                + "takes the camera.", Category.COMBAT);
        group("P crit");
        chance = add(new NumberSetting("Chance", "Chance to p-crit each time a hit knocks you into the air; a failed roll sits "
                + "that one out.", 100, 0, 100, 1).unit("%"));
        maxDistance = add(new NumberSetting("Max distance", "Only p-crit an opponent within this many blocks, feet to feet. A p-crit "
                + "wants them close; the game's own reach still limits the click.", 3, 0.5, 6, 0.1).unit(" blocks"));
        weaponsOnly = add(new BoolSetting("Weapon only", "Only p-crit with a sword, axe, spear, mace or trident in hand.", true));
        instance = this;
    }

    /**
     * Called by the knockback packet mixin when the server sends the player a new velocity: an upward one is the
     * opponent's hit lifting you, so it arms a p-crit if Chance passes.
     */
    public static void knockedUp(Vec3 motion) {
        AutoPCrit m = instance;
        if (m == null || !m.isEnabled() || mc.player == null) return;
        if (motion.y <= 0.05) return; // not knocked upwards
        if (ThreadLocalRandom.current().nextDouble() * 100 >= m.chance.get()) {
            m.armed = false;
            return;
        }
        m.armed = true;
        m.airborne = !mc.player.onGround();
        m.armedAt = System.nanoTime();
    }

    @Override
    protected void onEnable() {
        reset();
        InputLock.release(this);
        clicked = false;
    }

    @Override
    protected void onDisable() {
        reset();
        InputLock.release(this);
        clicked = false;
    }

    private void reset() {
        armed = false;
        airborne = false;
        armedAt = 0;
    }

    @Override
    public void onTick() {
        if (!clicked) return;
        clicked = false;
        InputLock.release(this);
    }

    @Override
    public String suffix() {
        return armed ? "p crit" : null;
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }
        if (!armed) return;
        long now = System.nanoTime();
        if (mc.player.onGround()) {
            if (airborne) {
                reset(); // landed before the p-crit: the moment is gone
            } else if (now - armedAt > MAX_WAIT) {
                reset(); // the knock-up never carried the player off the ground
            }
            return;
        }
        airborne = true;
        if (!ready()) return; // a screen or another module's hands: wait, still armed
        if (now - armedAt > MAX_WAIT) {
            reset(); // the fall took too long (levitation, a boat, a wall)
            return;
        }
        if (!falling() || !canCrit() || charge() < CHARGED) return;
        if (weaponsOnly.get() && !Targets.weapon(mc.player.getMainHandItem())) return;
        if (target() == null) return;
        if (!InputSim.click(mc.options.keyAttack)) {
            reset(); // the attack key has no bind
            return;
        }
        // Hold the hands until the end of the tick: Trigger Bot and Auto Clicker see the lock in their own pre-tick
        // and don't send a second swing at the same moment.
        InputLock.take(this);
        clicked = true;
        reset(); // one p-crit per knock-up
    }

    /** Whether the hands and the view are free for the click right now. */
    private boolean ready() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return false;
        if (Freecam.active() != null) return false;
        if (MouseSim.active()) return false; // another module is turning the view: the click would go at a view it is still moving
        return !InputLock.heldByOther(this); // another module has the hands (Auto Totem)
    }

    /** The game's own fall check: airborne and falling, not merely rising from the knock-up. */
    private boolean falling() {
        return !mc.player.onGround() && mc.player.fallDistance > 0;
    }

    /**
     * The game's crit rule, minus the fall itself and minus the client's sprint flag: the hit stops sprint on the
     * server, so the client still showing a sprint must not give the p-crit up. A sprint that is really still running
     * on the server turns the click into a normal hit instead.
     */
    private boolean canCrit() {
        Player p = mc.player;
        return !p.onClimbable() && !p.isInWater() && !p.isMobilityRestricted() && !p.isPassenger()
                && !p.getAbilities().flying; // elytra flight can still crit: the game does not check isFallFlying
    }

    /** The player under the crosshair within Max distance, or null. */
    private Player target() {
        HitResult hit = Crosshair.current();
        if (!(hit instanceof EntityHitResult e)) return null;
        if (!(e.getEntity() instanceof Player p) || p == mc.player) return null;
        if (!p.isAlive() || p.isDeadOrDying() || p.isRemoved() || p.isSpectator()) return null;
        if (p.isCreative() || mc.player.isAlliedTo(p)) return null; // not an opponent: a creative player can't be hurt, a teammate shouldn't be hit
        return mc.player.distanceTo(p) <= maxDistance.get() ? p : null;
    }

    private static float charge() {
        return mc.player.getAttackStrengthScale(0.5f);
    }
}
