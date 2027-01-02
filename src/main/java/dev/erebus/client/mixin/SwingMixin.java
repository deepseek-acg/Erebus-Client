package dev.erebus.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.erebus.client.module.combat.Backtrack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Skips the arm swing that follows an attack Backtrack cancelled: the arm itself, and the punch packet the game sends
 * for it. The attack never went out, so its swing must not go out alone.
 */
@Mixin(Minecraft.class)
public abstract class SwingMixin {
    /** The swing of the click being handled was skipped, so its punch is too. */
    @Unique private boolean erebus$skipPunch;

    @WrapOperation(method = "startAttack", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/player/LocalPlayer;swing(Lnet/minecraft/world/InteractionHand;"
                    + "Lnet/minecraft/world/item/component/SwingAnimation;Z)Z"))
    private boolean erebus$swing(LocalPlayer player, InteractionHand hand, SwingAnimation animation, boolean toSelf,
                                 Operation<Boolean> original) {
        erebus$skipPunch = Backtrack.suppressSwing(hand);
        return !erebus$skipPunch && original.call(player, hand, animation, toSelf);
    }

    @WrapOperation(method = "startAttack", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private void erebus$punch(ClientPacketListener connection, Packet<?> packet, Operation<Void> original) {
        if (!erebus$skipPunch) original.call(connection, packet);
        erebus$skipPunch = false;
    }
}
