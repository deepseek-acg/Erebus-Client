package dev.erebus.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The ticks a held jump key still does nothing for, after the last jump. */
@Mixin(LivingEntity.class)
public interface JumpDelayAccessor {
    @Accessor("noJumpDelay")
    int erebus$jumpDelay();
}
