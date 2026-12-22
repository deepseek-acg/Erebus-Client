package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.legacy.ClickerPlan;
import dev.erebus.client.module.combat.legacy.LegacyHitMemory;
import dev.erebus.client.module.render.Freecam;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A combat module of the legacy (1.8) side: built around the ten ticks after a hit in which an equal hit does nothing,
 * and only there while that side is open (see {@link #legacyOnly()}). The set shares the hands through
 * {@link InputLock}: Auto Heal and Auto Rod take them for a slot of their own, and Left Clicker and Auto Block wait
 * meanwhile.
 *
 * <p>Each one hears about your hits and the knockback you take from here, so what counts as a hit is decided once.
 */
public abstract class LegacyModule extends Module {
    private static final List<LegacyModule> SET = new ArrayList<>();

    /** The tick a player last hurt you on, by your own tick count, and whose count that is. */
    private static int hurtByPlayerAt = -1000;
    private static Player watched;

    LegacyModule(String name, String description) {
        super(name, description, Category.COMBAT);
        SET.add(this);
    }

    @Override
    public final String legacyOnly() {
        return name + " is made for 1.8 combat.";
    }

    /** Called by the attack hook for every attack on an entity, before it goes out. */
    public static void attacked(Entity target) {
        if (!LegacyMode.active() || mc.player == null || !(target instanceof LivingEntity le)) return;
        boolean counts = !wasted(le);
        for (LegacyModule m : SET) if (m.isEnabled()) m.onHit(le, counts);
    }

    /** Called by the knockback hook when the server sets your motion, before the tick that applies it. */
    public static void knocked(Vec3 motion) {
        if (!LegacyMode.active() || mc.player == null) return;
        for (LegacyModule m : SET) if (m.isEnabled()) m.onKnock(motion);
    }

    /** Your attack on {@code target} is going out; {@code counts} is false for one into a window it can't land in. */
    protected void onHit(LivingEntity target, boolean counts) {
    }

    /** The server set your motion: a hit's knockback, or something else that pushed you. */
    protected void onKnock(Vec3 motion) {
    }

    /** Whether a hit on them now would do nothing (see {@link ClickerPlan#wasted}). */
    static boolean wasted(LivingEntity le) {
        return ClickerPlan.wasted(LegacyHitMemory.ticksToOpen(le), HitSelect.critNow(), LegacyHitMemory.critIn(le));
    }

    /** Whether you are in the game with nothing over it: no screen, no Freecam, alive, not driving a boat. */
    static boolean playing() {
        return mc.player != null && mc.level != null && mc.screen == null && mc.mouseHandler.isMouseGrabbed()
                && !mc.player.isSpectator() && !mc.player.isDeadOrDying() && !mc.player.isHandsBusy()
                && Freecam.active() == null;
    }

    /** Who has the hands instead of this module, for its status, or null when they are free or its own. */
    final String handsTaken() {
        return InputLock.heldByOther(this) ? InputLock.holderName() + " has the hands" : null;
    }

    /** Whether a player hurt you within the last {@code ticks} ticks. Ask every tick: that is how it sees the hits. */
    static boolean hurtByPlayerWithin(int ticks) {
        Player me = mc.player;
        if (me != watched) { // a respawn makes a new player, whose tick count starts over
            watched = me;
            hurtByPlayerAt = -1000;
        }
        var source = me.hurtTime > 0 ? me.getLastDamageSource() : null;
        if (source != null && source.getEntity() instanceof Player p && p != me) hurtByPlayerAt = me.tickCount;
        return me.tickCount - hurtByPlayerAt <= ticks;
    }

    /** From your eyes to the nearest point of their hitbox: how the game measures reach. */
    static double gap(LivingEntity le) {
        return Math.sqrt(le.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }
}
