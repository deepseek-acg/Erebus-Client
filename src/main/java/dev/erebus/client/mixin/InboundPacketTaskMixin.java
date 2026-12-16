package dev.erebus.client.mixin;

import dev.erebus.client.module.combat.KnockbackDelay;
import dev.erebus.client.module.combat.knockbackdelay.InboundPacketTask;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets KnockbackDelay hold the player's own queued knockback velocity task on the client thread, before its vanilla
 * handler runs, and replay it later through the same {@code handle()} method. All other inbound tasks run immediately.
 * Replaying through {@code handle()} keeps the vanilla accepting-message check and error handling and runs every other
 * handler mixin in the right order.
 */
@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
public abstract class InboundPacketTaskMixin implements InboundPacketTask {
    @Shadow
    public abstract Packet<?> packet();

    @Shadow
    public abstract PacketListener listener();

    @Invoker("handle")
    protected abstract void erebus$handleOriginal();

    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void erebus$knockbackDelay(CallbackInfo ci) {
        if (KnockbackDelay.tryHold((InboundPacketTask) (Object) this)) ci.cancel();
    }

    @Override
    public Packet<?> erebus$packet() {
        return packet();
    }

    @Override
    public PacketListener erebus$listener() {
        return listener();
    }

    @Override
    public void erebus$replay() {
        erebus$handleOriginal();
    }
}
