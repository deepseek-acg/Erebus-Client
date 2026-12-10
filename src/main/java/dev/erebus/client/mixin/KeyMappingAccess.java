package dev.erebus.client.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Presses of a binding the game hasn't handled yet. Crystal Aura holds its own click back while the player has one
 * queued on the attack or use key, so the two never go out in the same tick; Auto Shield holds the player's attack
 * clicks over the tick its shield comes down, which would otherwise swallow them.
 */
@Mixin(KeyMapping.class)
public interface KeyMappingAccess {
    @Accessor("clickCount")
    int erebus$clickCount();

    @Accessor("clickCount")
    void erebus$setClickCount(int count);
}
