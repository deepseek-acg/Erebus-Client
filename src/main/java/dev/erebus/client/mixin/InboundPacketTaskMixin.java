package dev.erebus.client.mixin;

import dev.erebus.client.input.InboundGate;
import dev.erebus.client.input.InboundPacketTask;
import dev.erebus.client.module.combat.Backtrack;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets {@link InboundGate} hold incoming game tasks on the client thread, before their vanilla handler runs, for Blink
 * and KnockbackDelay, and replay them later in order through the same {@code handle()} method. Replaying through
 * {@code handle()} keeps the vanilla accepting-message check and error handling and runs every other handler mixin in
 * the right order.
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
    private void erebus$inboundGate(CallbackInfo ci) {
        if (InboundGate.intercept((InboundPacketTask) (Object) this)) {
            ci.cancel();
            return;
        }
        Backtrack.beforeInbound(packet());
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
