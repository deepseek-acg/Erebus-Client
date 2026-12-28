package dev.erebus.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * The game's cooldown between uses while the use key is held. Held, the game uses the item again whenever it reaches
 * zero; Auto Mend keeps it from doing that while it does the clicking itself.
 */
@Mixin(Minecraft.class)
public interface MinecraftAccess {
    @Accessor("rightClickDelay")
    int erebus$rightClickDelay();

    @Accessor("rightClickDelay")
    void erebus$setRightClickDelay(int ticks);

    /** Ticks the game still ignores attack clicks after a swing at nothing (while left click stays held). */
    @Accessor("missTime")
    int erebus$missTime();

    /** The game's crosshair pick: what the player is looking at right now. */
    @Invoker("pick")
    void erebus$pick(float partialTicks);
}
