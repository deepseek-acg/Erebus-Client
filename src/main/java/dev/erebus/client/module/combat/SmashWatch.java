package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.SmashPlan.After;
import dev.erebus.client.module.combat.crystal.KnockbackPrior;
import dev.erebus.client.module.combat.crystal.Latency;
import dev.erebus.client.module.combat.crystal.TargetTrack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.LivingEntity;

/** Someone a dive just smashed, watched until it shows whether a crystal can follow without another hit. */
final class SmashWatch {
    /** Ticks past the ping the server may take to show a hit. */
    private static final int ANSWER_SLACK = 4;
    /** Ticks past their hurt time a crystal for someone who came down again may still take. */
    private static final int CRYSTAL_SLACK = 3;
    /** Ticks before their hurt time ends by which Crystal Aura is at work if it is going to be. */
    private static final int CRYSTAL_READY = 3;

    private final LivingEntity target;
    private final TargetTrack track;
    private final Latency latency = new Latency();
    private int now;
    private int lastCooldown;
    private int hurts;
    private int canBeHurtAt;
    /** They were high enough for a crystal, so one may still be on its way as they come down. */
    private boolean wasUp;

    /** Made as the smash goes out. {@code f} is its damage before armor. */
    SmashWatch(LivingEntity target, KnockbackPrior.Hit hit, float f) {
        this.target = target;
        track = new TargetTrack(target);
        seed();
        track.update(now, latency);
        lastCooldown = target.damageCooldownTime;
        track.ourHit(now, hit, f, true, latency);
        canBeHurtAt = track.hurtWindow().freeClickTick();
    }

    LivingEntity target() {
        return target;
    }

    /** Once a tick, from the one after the smash. */
    void tick() {
        now++;
        seed();
        int cooldown = target.damageCooldownTime;
        if (cooldown > lastCooldown) hurts++;
        lastCooldown = cooldown;
        track.update(now, latency);
        canBeHurtAt = track.hurtWindow().freeClickTick();
    }

    /** What to do about them now. {@code crystals} says whether Crystal Aura is at work. */
    After next(boolean crystals) {
        int answer = (int) Math.ceil(latency.answer()) + ANSWER_SLACK;
        boolean lifting = track.clearing(now);
        // the lift not seen yet, or only its first move, which says little of how fast they go up: it may be enough
        boolean unknown = track.onGround() || track.liftSeenAt() == track.serverFeetTick();
        boolean high = unknown || track.airborneIn(now, hurtTicksLeft());
        if (lifting && !unknown && high) wasUp = true;
        // high enough, but with no crystal in the making by now they would just come down again
        boolean staysUp = unknown || high && (crystals || hurtTicksLeft() > CRYSTAL_READY);
        boolean due = crystals && wasUp && hurtTicksLeft() > -CRYSTAL_SLACK;
        return SmashPlan.after(now, answer, hurts > 0, hurts > 1, lifting, staysUp, due);
    }

    /**
     * Whether a hit clicked {@code early} ticks from now throws them up: it has to count, and the game only lifts
     * someone who is on the ground when it lands (LivingEntity.knockback).
     */
    boolean liftable(int early) {
        return hurtTicksLeft() <= early && !track.airborneIn(now, early + (int) Math.ceil(latency.rtt()));
    }

    /** Ticks until a hit on them counts again, below zero once it does. */
    int hurtTicksLeft() {
        return canBeHurtAt - now;
    }

    private void seed() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null || mc.player == null) return;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        if (info != null) latency.seedPing(info.getLatency());
    }
}
