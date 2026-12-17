package dev.erebus.client.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * An entity's own hurt sound and volume. KnockbackDelay plays them locally for a hit made while incoming packets are
 * held, because the server's sound for that hit waits in the queue with everything else.
 */
@Mixin(LivingEntity.class)
public interface LivingEntitySoundInvoker {
    @Invoker("getHurtSound")
    SoundEvent erebus$hurtSound(DamageSource source);

    @Invoker("getSoundVolume")
    float erebus$soundVolume();
}
