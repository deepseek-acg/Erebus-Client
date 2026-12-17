package dev.erebus.client.mixin;

import dev.erebus.client.util.Ping;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Times the game's own prediction sequences for {@link Ping}: each use click, place or dig starts one, and the server's
 * acknowledgement ends it. Nothing is changed or sent.
 */
@Mixin(BlockStatePredictionHandler.class)
public abstract class PredictionMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void erebus$created(CallbackInfo ci) {
        Ping.newSequences();
    }

    @Inject(method = "startPredicting", at = @At("RETURN"))
    private void erebus$started(CallbackInfoReturnable<BlockStatePredictionHandler> cir) {
        Ping.sent(((BlockStatePredictionHandler) (Object) this).currentSequence());
    }

    @Inject(method = "endPredictionsUpTo", at = @At("HEAD"))
    private void erebus$acked(int seq, ClientLevel level, CallbackInfo ci) {
        Ping.acked(seq);
    }
}
