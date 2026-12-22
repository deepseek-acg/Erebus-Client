package dev.erebus.client.module.combat;

import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/**
 * Turns your view onto the opponent nearest your crosshair, so Trigger Bot never waits for your own mouse: the
 * weapon is already on them when a click is due (every hit is full on the 1.8 side), which is what lands the first
 * hit of a fight and every hit of a combo. Once the camera has arrived it only holds the view ({@link MouseSim#settled()}), so Trigger Bot may
 * click; when they move out from under the crosshair it turns again, and when nobody is left it lets go.
 *
 * <p>Simulated mouse movement only ({@link MouseSim}): the turn goes through your sensitivity, in whole mouse
 * steps, along a fast eased path with a slight bow; it never writes the player's rotation. It follows the opponent
 * Trigger Bot is clicking at and otherwise uses its target filters as it has them set (Friends, teammate, invisible,
 * bot and creative skips); its own Range only starts the turn before they reach Trigger Bot's Distance. Holding the
 * camera while it turns means your own mouse can't fight the lock; off, your movement is added to the turn.
 */
public final class AimLock extends Module {
    private final NumberSetting range;
    private final NumberSetting fov;
    private final RangeSetting turnSpeed;
    private final BoolSetting holdMouse;
    private final BoolSetting withTrigger;
    private final BoolSetting weaponsOnly;
    private final BoolSetting mobs;

    private LivingEntity target;
    /** Why it isn't turning right now (shown in the module list) or null. */
    private String why;
    /** Whether this module is the one holding the current MouseSim turn, so it keeps re-aiming it. */
    private boolean turning;
    /** The view this module last asked MouseSim to turn to, to tell its turn from another module's. */
    private float lastYaw;
    private float lastPitch;
    private MouseSim.Profile profile;
    private float profileHigh;
    private float profileLow;

    public AimLock() {
        super("Aim Lock", "Locks onto the opponent closest to your crosshair, but never through walls. Made to be "
                + "used with Trigger Bot, or with Left Clicker on the 1.8 side.", Category.COMBAT);
        group("Targets");
        range = add(new NumberSetting("Range", "Maximum target distance, in blocks.", 6, 1, 12, 0.1)
                .unit(" blocks"));
        fov = add(new NumberSetting("FOV", "Only target opponents within this cone around your crosshair.",
                60, 10, 180, 1).unit("°"));
        mobs = add(new BoolSetting("Target mobs", "Also target hostile mobs. Requires Target mobs in Trigger Bot to be on.", false));
        group("Aim");
        turnSpeed = add(new RangeSetting("Turn speed", "Turn speed range in degrees per second. Starts fast and eases down as it " +
                "lines up.", 25, 900, 5, 3000, 5).unit("°/s").logScale().legacyNumber());
        holdMouse = add(new BoolSetting("Hold mouse", "Ignore your mouse movement while aiming. Off lets your movement add to "
                + "the turn.", true));
        group("Activation");
        withTrigger = add(new BoolSetting("Only with Trigger Bot", "Only aim while Trigger Bot is enabled.", true));
        weaponsOnly = add(new BoolSetting("Weapon only", "Only aim while holding a sword, axe, spear, mace or trident.", true));
    }

    @Override
    protected void onEnable() {
        target = null;
        why = null;
        turning = false;
    }

    @Override
    protected void onDisable() {
        release();
        target = null;
        why = null;
    }

    @Override
    public String suffix() {
        if (target == null) return why;
        if (mc.player == null) return null; // a disconnect: the HUD can render before the next pre-tick clears it
        return String.format(Locale.ROOT, "%s %.1fm", target.getName().getString(), mc.player.distanceTo(target));
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            release();
            target = null;
            return;
        }
        if (!allowed()) {
            release();
            target = null;
            return;
        }
        LivingEntity aim = pick();
        if (aim == null) {
            release();
            target = null;
            return;
        }
        target = aim;
        Crosshair.Aim view = Crosshair.solve(aim, Crosshair.AimPoint.NEAREST);
        if (view == null) view = Crosshair.viewTo(aim.getBoundingBox().getCenter());
        double off = Math.hypot(Mth.wrapDegrees(view.yaw() - mc.player.getYRot()), view.pitch() - mc.player.getXRot());
        // a strafing opponent moves a couple of degrees every tick. Re-aiming for every step would leave the camera
        // moving all the time and Trigger Bot would never see it settled, so a view this close already has the
        // crosshair on their hitbox (a degree is 0.05 blocks at 3): keep the turn and let Trigger Bot click.
        if (turning && off <= 1.5) {
            // keep the held turn alive: MouseSim lets a turn nobody refreshed for 200 ms go, and this one is not
            // retargeted while the view is already on them. Same view, so nothing moves.
            MouseSim.aim(lastYaw, lastPitch, profile(), holdMouse.get());
            return;
        }
        lastYaw = view.yaw();
        lastPitch = view.pitch();
        MouseSim.aim(lastYaw, lastPitch, profile(), holdMouse.get());
        turning = true;
    }

    /** Whether the hands, the camera and the view are free to turn right now. */
    private boolean allowed() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) {
            why = "menu open";
            return false;
        }
        if (mc.player.isSpectator() || mc.player.isDeadOrDying()) return false;
        if (Freecam.active() != null) {
            why = "freecam";
            return false;
        }
        if (weaponsOnly.get() && !Targets.weapon(mc.player.getMainHandItem())) {
            why = "no weapon";
            return false;
        }
        if (withTrigger.get()) {
            var modules = Erebus.modules();
            TriggerBot bot = modules == null ? null : modules.get(TriggerBot.class);
            boolean legacy = LegacyMode.active(); // Left Clicker is the one that clicks there
            if (legacy ? !LegacyClicker.on() : bot == null || !bot.isEnabled()) {
                why = legacy ? "clicker off" : "trigger bot off";
                return false;
            }
        }
        if (InputLock.heldByOther(this)) {
            String holder = InputLock.holderName();
            why = holder == null ? "another module has the hands" : holder + " has the hands";
            return false;
        }
        // another module has taken the camera since: let go of it rather than turning it back
        if (turning && !MouseSim.aimingAt(lastYaw, lastPitch)) turning = false;
        if (MouseSim.active() && !turning) {
            why = "camera busy"; // another module is turning the view
            return false;
        }
        why = null;
        return true;
    }

    /** The turn profile, rebuilt only when either end of Turn speed changes. */
    private MouseSim.Profile profile() {
        float high = turnSpeed.highFloat(), low = turnSpeed.lowFloat();
        if (profile == null || profileHigh != high || profileLow != low) {
            profileHigh = high;
            profileLow = low;
            profile = new MouseSim.Profile(high, low, 14f, 0.15f, 0f, 1.5f, 1e9f);
        }
        return profile;
    }

    /** The current target while it's still valid, else the opponent nearest the crosshair. */
    private LivingEntity pick() {
        // whoever Trigger Bot is clicking at right now comes first: the view stays exactly where its click goes
        LivingEntity held = TriggerBot.aimTarget();
        if (valid(held)) return held;
        LivingEntity best = valid(target) ? target : null;
        // once the view is on someone Trigger Bot can click, keep it there: switching every tick would leave the
        // camera moving all the time and Trigger Bot would never see it settled
        if (best != null && TriggerBot.clickable(best)) return best;
        double bestScore = best == null ? Double.MAX_VALUE : score(best);
        Iterable<? extends Entity> pool = mobs.get()
                ? mc.level.getEntitiesOfClass(LivingEntity.class,
                        mc.player.getBoundingBox().inflate(range.get() + 2), e -> e != mc.player)
                : mc.level.players();
        for (Entity e : pool) {
            if (!(e instanceof LivingEntity le) || le == mc.player || le == best || !valid(le)) continue;
            double score = score(le);
            if (score < bestScore) {
                bestScore = score;
                best = le;
            }
        }
        if (best == null) why = "nobody in the cone";
        return best;
    }

    /**
     * How near the crosshair they are, with someone Trigger Bot can click right now coming first: pre-aiming at
     * someone its Distance can never click (its own Range is longer, to start the turn early) must not keep the view
     * away from the fight that is actually there.
     */
    private double score(LivingEntity le) {
        return Targets.angleTo(le) + (TriggerBot.clickable(le) ? 0 : 45);
    }

    /** Lets go of the view this module is holding, without touching a turn another module owns. */
    private void release() {
        if (turning) MouseSim.stop(); // nobody is left: give the camera back now, not after the stale-turn timeout
        turning = false;
    }

    /** Whether this opponent may be turned to: Trigger Bot's own target filters, plus this range and cone. */
    private boolean valid(LivingEntity le) {
        if (le == null || !le.isAlive() || le.isSpectator() || le.isRemoved() || le.isDeadOrDying()) return false;
        if (!(le instanceof Player) && !(mobs.get() && TriggerBot.targetsMobs() && le instanceof Enemy)) return false;
        if (mc.player.distanceTo(le) > range.get()) return false;
        if (TriggerBot.filtered(le)) return false; // friends, team, invisible, bots and creative, as Trigger Bot has them set
        if (Targets.angleTo(le) > fov.get() / 2) return false;
        return Targets.visible(le);
    }
}
