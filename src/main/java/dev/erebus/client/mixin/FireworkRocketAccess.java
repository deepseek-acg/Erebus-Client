package dev.erebus.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Whether a firework rocket is the one pushing a glider, and whom: the game keeps both private. Auto Mace reads them
 * to know a rocket is still burning under the player while it times taking the elytra off.
 */
@Mixin(FireworkRocketEntity.class)
public interface FireworkRocketAccess {
    /** Whether the rocket is fixed to someone (the synced attachment), rather than flying on its own. */
    @Invoker("isAttachedToEntity")
    boolean erebus$attached();

    /** Who it is fixed to, once its own tick has looked them up; null before that. */
    @Accessor("attachedToEntity")
    LivingEntity erebus$attachedTo();
}
