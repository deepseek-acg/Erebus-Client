package dev.erebus.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How many ticks an arm swing has run: 0 when it starts, one more after each of the entity's ticks. */
@Mixin(LivingEntity.SwingState.class)
public interface SwingStateAccess {
    @Accessor("ticks")
    int erebus$ticks();
}
