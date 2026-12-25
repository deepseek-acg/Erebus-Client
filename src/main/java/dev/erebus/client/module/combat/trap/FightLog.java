package dev.erebus.client.module.combat.trap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Who you are fighting and how it goes, for the modules that pick their moment: your last hit on a player or a mob
 * and the last time a player hurt you, in your own ticks. Updated from the attack hook and from the modules' ticks
 * (once a tick).
 */
public final class FightLog {
    private static final Minecraft mc = Minecraft.getInstance();
    /** Ticks a fight lasts after the last hit either way. */
    public static final int FIGHT_TICKS = 60;

    private static LocalPlayer watched;
    private static int lastTick = Integer.MIN_VALUE;
    private static int lastHit = -1000, lastHurt = -1000, lastHurtTime;
    private static int lastTargetId = -1;

    private FightLog() {
    }

    /** Called when the game has sent an attack. */
    public static void attacked(Player player, Entity target) {
        // mobs too: the modules can be set to target them, and a mob is what a test fights
        if (player != mc.player || !(target instanceof LivingEntity)) return;
        sync();
        lastHit = player.tickCount;
        lastTargetId = target.getId();
    }

    /** Brings the log up to this tick: notes a hurt from a player as it starts. */
    public static void tick() {
        LocalPlayer p = mc.player;
        if (p == null) return;
        sync();
        if (p.tickCount == lastTick) return;
        lastTick = p.tickCount;
        // the hurt animation restarts on every hit: a rise of its timer is a new one
        if (p.hurtTime > lastHurtTime && byPlayer(p.getLastDamageSource())) lastHurt = p.tickCount;
        lastHurtTime = p.hurtTime;
    }

    /** A respawn or a new world makes a new player, whose tick count starts over. */
    private static void sync() {
        if (mc.player == watched) return;
        watched = mc.player;
        lastTick = Integer.MIN_VALUE;
        lastHit = lastHurt = -1000;
        lastHurtTime = 0;
        lastTargetId = -1;
    }

    private static boolean byPlayer(DamageSource src) {
        if (src == null) return false;
        return src.getEntity() instanceof Player p && p != mc.player || src.getDirectEntity() instanceof Player;
    }

    /** Your tick of your last hit on a player or a mob. */
    public static int lastHit() {
        return lastHit;
    }

    /** Your tick of the last time a player hurt you. */
    public static int lastHurt() {
        return lastHurt;
    }

    /** Ticks since your last hit on this player, or a large number when you hit someone else last. */
    public static int sinceHit(Entity target) {
        if (mc.player == null || target == null || target.getId() != lastTargetId) return 1000;
        return mc.player.tickCount - lastHit;
    }

    /** Whether you are in a fight: a hit either way in the last few seconds. */
    public static boolean fighting() {
        if (mc.player == null) return false;
        int now = mc.player.tickCount;
        return now - lastHit <= FIGHT_TICKS || now - lastHurt <= FIGHT_TICKS;
    }

    /** The one you last hit, if they are still here. */
    public static LivingEntity lastTarget() {
        if (mc.level == null || lastTargetId < 0) return null;
        return mc.level.getEntity(lastTargetId) instanceof LivingEntity le && le.isAlive() ? le : null;
    }
}
