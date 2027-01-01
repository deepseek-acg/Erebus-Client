package dev.erebus.client.module.combat;

import dev.erebus.client.mixin.LocalPlayerAccess;
import dev.erebus.client.module.combat.crystal.KnockbackPrior;
import dev.erebus.client.module.combat.crystal.Smash;
import dev.erebus.client.module.combat.crystal.WeaponMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;

/**
 * Notices a smash at the end of an elytra dive, yours or Auto Mace's, and has crystals follow it: Crystal Aura's when
 * the smash throws them up, and Auto Hit Crystal's hit first when it doesn't. Both work for it even while they are off.
 */
public final class DiveSmash {
    private final ServerFall fallTrack = new ServerFall();
    private double fall;
    private boolean dived;
    private SmashWatch smash;

    /** Once a tick, before anything of that tick is clicked. */
    public void tick() {
        LocalPlayer p = Minecraft.getInstance().player;
        smash = null;
        if (p == null) {
            reset();
            return;
        }
        fall = fallTrack.update(p, fall, AutoMace.keyPush());
        if (p.isFallFlying()) dived = true;
        else if (p.onGround() || p.isInWater()) dived = false;
    }

    public void reset() {
        fallTrack.reset();
        fall = 0;
        dived = false;
        smash = null;
    }

    /** Whether a smash now would be the end of a dive, with crystals to follow it. */
    public boolean ready() {
        return dived && CrystalAura.canChain();
    }

    /** An attack is about to go out. */
    public void attacking(Entity target) {
        LocalPlayer p = Minecraft.getInstance().player;
        smash = null;
        if (p == null || !ready() || !(target instanceof LivingEntity le) || !AutoHitCrystal.wouldHit(le)) return;
        ItemStack mace = p.getMainHandItem();
        if (!(mace.getItem() instanceof MaceItem) || !MaceMath.smash(p.onGround(), p.isFallFlying(),
                p.hasEffect(MobEffects.SLOW_FALLING), p.getAbilities().flying, fall)) {
            return;
        }
        if (!Smash.chains(true, WeaponMath.windBurst(mace, p))) return;
        boolean sprint = p.isSprinting() && p.getAttackStrengthScale(0.5f) > 0.9f;
        var hit = new KnockbackPrior.Hit(p.getX(), p.getZ(), ((LocalPlayerAccess) p).erebus$yRotLast(), sprint,
                WeaponMath.knockbackLevel(mace, p));
        smash = new SmashWatch(le, hit, WeaponMath.hitF(p, WeaponMath.crit(p), fall));
        // before the hit: it has to be listening when that goes out
        if (!CrystalAura.followsHits()) CrystalAura.chainSmash(le, fall);
    }

    /** The attack went out. */
    public void attacked(Player player, Entity target) {
        if (smash == null || player != Minecraft.getInstance().player || smash.target() != target) return;
        AutoHitCrystal.afterSmash(smash);
        smash = null;
    }
}
