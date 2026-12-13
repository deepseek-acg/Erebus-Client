package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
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
 * for the 1.5x crit. A p-crit wants them close, and the module waits for your weapon to reach the game's 90% crit
 * gate, your crosshair to be on them and your fall to begin.
 *
 * <p>Real attack clicks only: it never aims, never turns the camera and never touches your sprint. A level or
 * downward knock-up, a hit that can't crit (water, climbing, sprinting, blindness, riding or creative flight), a
 * landed player or a wait longer than 3 seconds gives that p-crit up; an elytra descent can still crit. Being hit
 * doesn't stop your sprint (only your own sprint hit does), so while you sprint the click would be a plain hit and is
 * not sent (on the legacy side it is: a 1.8 server's crit has no sprint rule). Chance decides per knock-up whether it tries;
 * the game's own reach still limits the click.
 */
public final class AutoPCrit extends Module {
    private static AutoPCrit instance;

    /** Attack charge that clears the game's 0.9 crit gate, so a crit still fits into the fall. */
    private static final float CHARGED = 0.9f;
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
        super("Auto P Crit", "P-crits the opponent after their hit knocks you into the air: while you fall with a weapon ready "
                + "(every hit is full on the 1.8 side) and your crosshair on them, it clicks attack for the 1.5x crit. Real attack clicks only; it never aims or "
                + "takes the camera. A 1.8 server has no charge and lets a sprinting hit crit, so the legacy side only waits for the fall.", Category.COMBAT);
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
    public String warning() {
        var modules = dev.erebus.client.Erebus.modules();
        var sprint = modules == null ? null : modules.get(dev.erebus.client.module.movement.AutoSprint.class);
        // a 1.8 server lets a sprinting hit crit: Auto Sprint costs nothing there
        return sprint != null && sprint.isEnabled() && !LegacyMode.active()
                ? "Auto Sprint keeps you sprinting, and a sprinting hit can't crit. Turn it off (or let go of sprint) for p-crits."
                : null;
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
        if (!falling() || !canCrit() || charge() <= CHARGED) return; // the game counts a crit above 0.9, not at it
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

    /**
     * Whether a p-crit is armed and you're in the air for it: Trigger Bot holds its own click meanwhile, so it doesn't
     * spend the charge on the way up that this fall's crit needs.
     */
    public static boolean waiting() {
        AutoPCrit m = instance;
        // only while the p-crit can still happen and is still to come: on the way up, with a crit possible (not
        // sprinting, not in water...) and a weapon in hand. Once falling it clicks at once or not at all, and a p-crit
        // that can't happen must not keep Trigger Bot from hitting back for the whole airtime.
        return m != null && m.isEnabled() && m.armed && mc.player != null && !mc.player.onGround() && !m.falling()
                && m.canCrit() && (!m.weaponsOnly.get() || Targets.weapon(mc.player.getMainHandItem()))
                && System.nanoTime() - m.armedAt <= 600_000_000L && m.chargedByFall();
    }

    /**
     * Whether the weapon will be charged enough by the time you start falling: the rest of the rise, at the weapon's
     * own charge rate. If not, the p-crit can't happen this airtime and holding Trigger Bot back only loses its hit.
     */
    private boolean chargedByFall() {
        double vy = mc.player.getDeltaMovement().y;
        int ticks = vy > 0 ? (int) Math.ceil(vy / 0.08) + 1 : 1;
        float perTick = 1f / Math.max(1f, mc.player.getCurrentItemAttackStrengthDelay());
        return charge() + perTick * ticks > CHARGED;
    }

    /** Whether the hands and the view are free for the click right now. */
    private boolean ready() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        // the game drops attack clicks while an item is in use or right after a swing at nothing: the p-crit would
        // be spent on a click that never went out
        if (mc.player.isUsingItem() || ((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() > 0) return false;
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return false;
        if (Freecam.active() != null) return false;
        // a turn still moving the view: the click would go at a view it is still moving. A settled hold (Aim Lock)
        // leaves the crosshair on them, so the p-crit's own crosshair check is the one that counts.
        if (MouseSim.active() && !MouseSim.settled()) return false;
        return !InputLock.heldByOther(this); // another module has the hands (Auto Totem)
    }

    /** The game's own fall check: airborne and falling, not merely rising from the knock-up. */
    private boolean falling() {
        return !mc.player.onGround() && mc.player.fallDistance > 0;
    }

    /**
     * The game's crit rule minus the fall itself. Sprint counts: being hit doesn't stop it (the client's flag is the
     * server's, and your own sprint hit clears both), and a sprinting click is a plain hit that spends the charge. Not in
     * The legacy side: a 1.8 server's crit has no sprint condition (1.8's EntityPlayer.attackTargetEntityWithCurrentItem), so a
     * sprinting fall crits there.
     */
    private boolean canCrit() {
        Player p = mc.player;
        return !p.onClimbable() && !p.isInWater() && !p.isMobilityRestricted() && !p.isPassenger()
                && (!p.isSprinting() || LegacyMode.active())
                && !p.getAbilities().flying; // elytra flight can still crit: the game does not check isFallFlying
    }

    /** The player under the crosshair within Max distance, or null. */
    private Player target() {
        HitResult hit = Crosshair.current();
        if (!(hit instanceof EntityHitResult e)) return null;
        if (!(e.getEntity() instanceof Player p) || p == mc.player) return null;
        if (!p.isAlive() || p.isDeadOrDying() || p.isRemoved() || p.isSpectator()) return null;
        // not an opponent: a creative player can't be hurt; teammates and Trigger Bot's Friends aren't hit
        if (p.isCreative() || TriggerBot.spared(p)) return null;
        return mc.player.distanceTo(p) <= maxDistance.get() ? p : null;
    }

    private static float charge() {
        return LegacyMode.charge(mc.player); // full on the legacy side: a 1.8 server has no charge to wait for
    }
}
