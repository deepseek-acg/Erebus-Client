package dev.erebus.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** An entity's arm swing, for {@link dev.erebus.client.util.Swings}. */
@Mixin(LivingEntity.class)
public interface LivingEntityAccess {
    @Accessor("swingState")
    LivingEntity.SwingState erebus$swingState();
}
