package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.legacy.LegacyCombat;
import dev.erebus.client.module.combat.select.SelectMath;
import net.minecraft.client.Minecraft;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;

/**
 * Whether their hurt window swallows a hit of yours. For half a second after a hit, another one that isn't stronger
 * does nothing at all (MC LivingEntity.hurtServer). Each module that asks keeps one of these and passes it every hit it
 * sees, since a hit you made earlier may be what opened the window the next one lands in.
 */
final class HitWindow {
    /** Charge above which a hit is a full one. */
    static final float FULL_CHARGE = 0.9f;
    /** Ticks past your ping in which the hurt window a hit opened can still show up here. */
    private static final int SLACK = 2;

    /** The window your last hit is in: whose (entity id), its first tick, and whether a full hit is in it. */
    private int target = -1;
    private int start;
    private boolean full;

    /**
     * Notes a hit about to go out and says whether their window swallows it.
     *
     * @param charge your weapon's charge for this hit
     * @param pingMs the round trip this hit goes out over, below 0 when nothing is known
     */
    boolean note(LivingEntity le, float charge, double pingMs) {
        DamageSource source = le.getLastDamageSource();
        // by the kind of damage too: whoever dealt it may be somewhere we can't see
        boolean byOpponent = source != null && (source.getEntity() instanceof LivingEntity
                || source.is(DamageTypeTags.IS_PLAYER_ATTACK) || source.is(DamageTypes.PLAYER_EXPLOSION));
        return note(Minecraft.getInstance().player.tickCount, le.getId(), le.hurtDuration, le.hurtTime, charge,
                byOpponent, LegacyCombat.pingTicks(pingMs));
    }

    /** {@link #note(LivingEntity, float, double)} on plain values. {@code byOpponent}: a fighter hurt them last. */
    boolean note(int now, int id, int hurtDuration, int hurtTime, float charge, boolean byOpponent, int pingTicks) {
        if (now < start) target = -1; // a new life or world counts its ticks from 0 again
        int own = id == target ? start : SelectMath.NO_HIT;
        boolean fullHit = charge > FULL_CHARGE;
        // on top of a weak hit of yours only a full one adds anything worth the name
        boolean swallowed = SelectMath.wastedInWindow(now, hurtDuration, hurtTime, own, full || !fullHit, byOpponent,
                pingTicks, SLACK);
        int window = SelectMath.windowOf(now, hurtDuration, hurtTime, own, pingTicks, SLACK);
        // a full hit on top of a weak one's window makes it a full one: the next is swallowed
        full = fullHit || window == own && full;
        target = id;
        start = window;
        return swallowed;
    }
}
