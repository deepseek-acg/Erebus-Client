package dev.erebus.client.mixin;

import dev.erebus.client.bot.Feet;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells the bot's {@link Feet} who sets the walking keys, so they can let go the moment a module or the player does.
 * While no Feet are at work nothing happens here.
 *
 * <p>A key with a toggle option ({@code ToggleKeyMapping}) changes through {@code setDown} here as well, with the state
 * it will have; one that ignores a call, as a toggle does when its key comes up, never gets here.
 */
@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin {
    @Inject(method = "setDown", at = @At("HEAD"))
    private void erebus$tellFeet(boolean down, CallbackInfo ci) {
        Feet.keySet((KeyMapping) (Object) this, down);
    }

    // a screen opens: every key goes up
    @Inject(method = "releaseAll", at = @At("HEAD"))
    private static void erebus$gameLetsGo(CallbackInfo ci) {
        Feet.gameLetsGo();
    }

    // a screen has closed: every key goes to what the fingers hold, with no screen open any more
    @Inject(method = "setAll", at = @At("HEAD"))
    private static void erebus$gameSetsKeys(CallbackInfo ci) {
        Feet.gameSetsKeys(true);
    }

    @Inject(method = {"releaseAll", "setAll"}, at = @At("RETURN"))
    private static void erebus$gameHasSetKeys(CallbackInfo ci) {
        Feet.gameSetsKeys(false);
    }
}
