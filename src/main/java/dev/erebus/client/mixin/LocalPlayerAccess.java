package dev.erebus.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The yaw last sent to the server in a movement packet (MC client/player/LocalPlayer.java:125, stored at :290), which is
 * the yaw the server holds. {@code yRotO} isn't it: every mouse delta is added to it too (MC Entity.java:479-487).
 * Crystal Aura's knockback prior needs the server's yaw, since the extra knockback goes along it.
 */
@Mixin(LocalPlayer.class)
public interface LocalPlayerAccess {
    @Accessor("yRotLast")
    float erebus$yRotLast();

    /** The pitch that goes with {@link #erebus$yRotLast}. */
    @Accessor("xRotLast")
    float erebus$xRotLast();
}
