package dev.erebus.client.mixin;

import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.HeldViewKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While a module holds your view, the movement keys the game reads (and sends to the server) are translated so your
 * player walks where your screen looks ({@link HeldViewKeys}). Done at the end of {@code KeyboardInput.tick}, where the
 * game has just read the keys and before the player moves or the input packet goes out, so the move and the packet
 * agree.
 */
@Mixin(KeyboardInput.class)
public abstract class HeldViewKeysMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void erebus$translateHeldViewKeys(CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if (player == null || player.input != (Object) this || !HeldViewKeys.active(player)) return;
        Input k = this.keyPresses;
        int forward = (k.forward() ? 1 : 0) - (k.backward() ? 1 : 0);
        int strafe = (k.left() ? 1 : 0) - (k.right() ? 1 : 0);
        int[] t = HeldViewKeys.translate(forward, strafe, player.getYRot(), HeldView.yaw());
        this.keyPresses = new Input(t[0] > 0, t[0] < 0, t[1] > 0, t[1] < 0, k.jump(), k.shift(), k.sprint());
        this.moveVector = new Vec2(t[1], t[0]).normalized();
    }
}
