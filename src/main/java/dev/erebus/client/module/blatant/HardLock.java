package dev.erebus.client.module.blatant;

import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.Friends;
import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.TextSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Aim Assist without the "assist": the target is picked here and the camera is turned onto its eyes, every frame,
 * using the game's own mouse counts. The player's own hand is ignored while a target is in range, so the lock holds
 * still and works with the mouse untouched; with no target the module returns nothing and the mouse is the player's
 * again. This is deliberately not subtle: the view snaps to the target and stays on it.
 */
public final class HardLock extends Module {
    private static HardLock instance;

    private NumberSetting range;
    private ModeSetting priority;
    private BoolSetting mobs;
    private BoolSetting throughWalls;
    private BoolSetting ignoreInvisible;
    private BoolSetting ignoreBots;
    private BoolSetting ignoreCreative;
    private BoolSetting ignoreTeam;
    private TextSetting friends;

    private LivingEntity target;
    /** Fractional mouse counts held over between frames, as a mouse can only report whole counts. */
    private double carryX, carryY;

    public HardLock() {
        super("HardLock", "Locks your aim onto an opponent and keeps it there. Your mouse cannot pull the view away while a target is in range, and it works without moving your mouse at all.", Category.BLATANT);
        range = add(new NumberSetting("Range", "How far away an opponent can be locked onto, in blocks.", 6.0, 1, 12, 0.1).unit(" blocks"));
        priority = add(new ModeSetting("Priority", "Which opponent to lock onto when several are in range.", "Distance", "Distance", "Crosshair"));
        mobs = add(new BoolSetting("Target mobs", "Also lock onto hostile mobs.", false));
        throughWalls = add(new BoolSetting("Through walls", "Also lock onto opponents behind blocks.", false));
        ignoreInvisible = add(new BoolSetting("Ignore invisible", "Skip invisible players.", true));
        ignoreBots = add(new BoolSetting("Ignore bots", "Skip players not in the tab list, such as NPCs and bots.", true));
        ignoreCreative = add(new BoolSetting("Ignore creative", "Skip players in creative mode.", true));
        ignoreTeam = add(new BoolSetting("Ignore teammates", "Skip teammates, recognized under Teams on the Client page.", true));
        friends = add(Friends.list(new TextSetting("Friends", "Player names to ignore, separated by commas.", "", 256).personal()));
        instance = this;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            target = null;
            return;
        }
        double reach = range.get();
        if (target != null && valid(target, reach)) return; // sticky: one target until it is gone or out of range
        target = null;
        carryX = carryY = 0;
        Iterable<? extends Entity> pool = mobs.get() ? mc.level.entitiesForRendering() : mc.level.players();
        double best = Double.MAX_VALUE;
        for (Entity e : pool) {
            if (!(e instanceof LivingEntity le) || !valid(le, reach)) continue;
            // distance, or how close the target is to the crosshair, whichever priority the player picked
            double score = priority.is("Crosshair") ? angleTo(le) : mc.player.distanceTo(le);
            if (score < best) {
                best = score;
                target = le;
            }
        }
        if (target == null) carryX = carryY = 0;
    }

    @Override
    public void onDisable() {
        target = null;
        carryX = carryY = 0;
    }

    @Override
    public String suffix() {
        LivingEntity t = target;
        return t == null || !isEnabled() ? null : t.getName().getString() + "  " + (int) Math.ceil(mc.player.distanceTo(t)) + "m";
    }

    /** This frame's whole camera movement in mouse counts, or null when nothing is locked. */
    public static double[] frameDelta() {
        HardLock m = instance;
        if (m == null || !m.isEnabled()) return null;
        return m.lock();
    }

    private double[] lock() {
        LivingEntity t = target;
        LocalPlayer p = mc.player;
        if (t == null || p == null) return null;
        // screens and menus take the mouse themselves; with the camera detached (Freecam) there is nothing to turn
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed() || Freecam.active() != null) return null;
        if (!valid(t, range.get())) return null;
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 eye = p.getEyePosition(pt);
        Vec3 aim = t.getEyePosition(pt);
        double dx = aim.x - eye.x, dy = aim.y - eye.y, dz = aim.z - eye.z;
        if (dx * dx + dy * dy + dz * dz < 1e-6) return null; // inside the head: there is no direction to turn to
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        double dYaw = Mth.wrapDegrees(yaw - p.getYRot());
        double dPitch = Math.clamp((double) pitch, -90.0, 90.0) - p.getXRot();
        // a mouse reports whole counts: keep the fraction for the next frame so the lock settles exactly on the target
        double perCount = MouseSim.degreesPerCount();
        double sx = dYaw / perCount + carryX, sy = dPitch / perCount + carryY;
        double cx = Math.rint(sx), cy = Math.rint(sy);
        carryX = sx - cx;
        carryY = sy - cy;
        if (mc.options.invertMouseX().get()) cx = -cx;
        if (mc.options.invertMouseY().get()) cy = -cy;
        return new double[]{cx, cy};
    }

    private boolean valid(LivingEntity le, double reach) {
        if (le == mc.player || !le.isAlive() || le.isDeadOrDying() || le.isRemoved() || le.isSpectator()) return false;
        if (!(le instanceof Player) && !(le instanceof Enemy)) return false;
        if (mc.player.distanceTo(le) > reach) return false;
        if (le instanceof Player p) {
            if (Friends.is(p)) return false;
            if (ignoreCreative.get() && p.isCreative()) return false;
            if (ignoreTeam.get() && Teams.mate(p)) return false;
            if (ignoreBots.get() && mc.getConnection() != null && mc.getConnection().getPlayerInfo(p.getUUID()) == null) {
                return false;
            }
        }
        if (ignoreInvisible.get() && le.isInvisibleTo(mc.player)) return false;
        return throughWalls.get() || visible(le);
    }

    /** Whether any of the head, middle or feet can be seen from the player's eyes. */
    private boolean visible(LivingEntity le) {
        Vec3 eye = mc.player.getEyePosition();
        AABB b = le.getBoundingBox();
        double cx = (b.minX + b.maxX) / 2, cz = (b.minZ + b.maxZ) / 2;
        for (double f : new double[]{0.9, 0.5, 0.1}) {
            Vec3 p = new Vec3(cx, b.minY + (b.maxY - b.minY) * f, cz);
            if (mc.level.clip(new ClipContext(eye, p, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player)).getType()
                    == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }

    /** Degrees between where the player looks and the target's middle. */
    private double angleTo(LivingEntity le) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 to = le.getBoundingBox().getCenter().subtract(eye).normalize();
        Vec3 look = mc.player.getViewVector(1f);
        return Math.toDegrees(Math.acos(Math.clamp(to.dot(look), -1.0, 1.0)));
    }
}
