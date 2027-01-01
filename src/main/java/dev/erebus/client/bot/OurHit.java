package dev.erebus.client.bot;

import dev.erebus.client.mixin.LocalPlayerAccess;
import dev.erebus.client.module.combat.crystal.KnockbackPrior;
import dev.erebus.client.module.combat.crystal.WeaponMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Our last hit with a weapon or the hand, for the bot to reckon with its knock before it shows. Only notes what the
 * game sends anyway.
 *
 * @param tick   our {@code tickCount} when it went out
 * @param target who it was on, as an entity id
 * @param knock  what the knock is worked out from
 */
public record OurHit(int tick, int target, KnockbackPrior.Hit knock) {
    /** Above this charge a sprint adds to the knock. */
    private static final float CHARGED = 0.9f;

    private static @Nullable OurHit coming, last;

    /** Before the game attacks, which resets the charge and ends the sprint. */
    public static void before(Player player, Entity target) {
        coming = null;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || player != p) return;
        boolean sprint = p.isSprinting() && p.getAttackStrengthScale(0.5f) > CHARGED;
        coming = new OurHit(p.tickCount, target.getId(), new KnockbackPrior.Hit(p.getX(), p.getZ(),
                ((LocalPlayerAccess) p).erebus$yRotLast(), sprint,
                WeaponMath.knockbackLevel(p.getMainHandItem(), p)));
    }

    /** The attack has gone out. */
    public static void sent(Player player) {
        if (coming == null || player != Minecraft.getInstance().player) return;
        last = coming;
        coming = null;
    }

    /** Our last hit if it was on them, or null. */
    static @Nullable OurHit last(Player on) {
        return last != null && last.target == on.getId() ? last : null;
    }
}
