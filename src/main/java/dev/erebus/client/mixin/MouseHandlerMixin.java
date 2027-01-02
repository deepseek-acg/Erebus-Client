package dev.erebus.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;

import dev.erebus.client.input.CursorLock;
import dev.erebus.client.input.MouseSim;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feeds {@link MouseSim}'s synthetic mouse counts (and the Aim Assist pull, HardLock's whole turn, Silent Aura's too)
 * into the game's own mouse handling, once per frame, sends your own movement to a held view
 * ({@link dev.erebus.client.input.HeldView}), gives a camera held too long back to you
 * ({@link dev.erebus.client.input.CameraGuard}), holds the cursor still for a module that moved it in a screen
 * ({@link CursorLock}), and keeps the player's clicks off an inventory a module is working in
 * ({@link dev.erebus.client.input.SlotGuard}). It is also where a module's inventory input waiting for its sub-tick
 * moment goes out ({@link dev.erebus.client.input.Jitter}).
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
    private void erebus$holdCursor(long window, double x, double y, double xrel, double yrel, CallbackInfo ci) {
        // while a module is working in a screen, the player's own mouse must not drag the cursor off the slot it
        // moved it to (the module's own moves follow the lock and pass through)
        if (CursorLock.hold(window, x, y)) ci.cancel();
    }

    // before anything can cancel the event: a release that is missed would leave the button held
    @Inject(method = "onButton", at = @At("HEAD"))
    private void erebus$followHeld(long window, net.minecraft.client.input.MouseButtonInfo button, int action,
                                   CallbackInfo ci) {
        dev.erebus.client.input.PlayerKeys.mouseSent(button.button(), action);
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void erebus$guardSlots(long window, net.minecraft.client.input.MouseButtonInfo button, int action, CallbackInfo ci) {
        if (dev.erebus.client.input.SlotGuard.blocksButton(window, button.button(), action)) ci.cancel();
    }

    @Inject(method = "onButton", at = @At("HEAD"))
    private void erebus$countClicks(long window, net.minecraft.client.input.MouseButtonInfo button, int action, CallbackInfo ci) {
        // the player's own presses, for the Inputs HUD; MouseClicks leaves out a module's own and clicks in a screen
        if (action == InputConstants.PRESS) {
            dev.erebus.client.input.MouseClicks.press(button.button());
            // the player's own hit, with attack on a mouse button, in game
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            var attack = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.getBoundKeyOf(mc.options.keyAttack);
            if (mc.gui.screen() == null && mc.player != null && mc.mouseHandler.isMouseGrabbed() && attack != null
                    && attack.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE
                    && attack.getValue() == button.button()) {
                dev.erebus.client.input.PlayerActs.noteAttack();
                dev.erebus.client.module.combat.BlockHit.manualAttackPressed();
            }
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void erebus$freezeWheel(long window, double dx, double dy, CallbackInfo ci) {
        // a module is placing blocks: the wheel would change them under it
        if (net.minecraft.client.Minecraft.getInstance().gui.screen() == null
                && dev.erebus.client.input.InputFreeze.active()) ci.cancel();
    }

    @Inject(method = "onScroll", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;setSelectedSlot(I)V", shift = At.Shift.AFTER))
    private void erebus$playerScrolledSlot(long window, double dx, double dy, CallbackInfo ci) {
        // the wheel moving the hotbar selection in game: the player switching slots by hand
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player != null) {
            dev.erebus.client.input.PlayerActs.noteSlot(mc.player.getInventory().getSelectedSlot());
        }
    }

    @Shadow
    private double accumulatedDX;
    @Shadow
    private double accumulatedDY;

    @Inject(method = "handleAccumulatedMovement", at = @At("HEAD"))
    private void erebus$syntheticMouse(CallbackInfo ci) {
        // once a frame, screen or not: a module's inventory input whose sub-tick moment has come goes out now
        dev.erebus.client.input.Jitter.frame();
        // only camera movement counts as the player's aim: in a screen these are cursor pixels (some of them a
        // module's own cursor moves), and reading them as flicks made Crystal Aura give up its spot around an inventory
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        boolean inGame = mc.gui.screen() == null && mc.mouseHandler.isMouseGrabbed();
        double handX = accumulatedDX, handY = accumulatedDY;
        if (inGame) MouseSim.noteUserMovement(handX, handY);
        boolean heldView = dev.erebus.client.input.HeldView.engaged();
        if (heldView) {
            // a module holds your view: your movement turns the view (and, during the catch-up, your player too), and
            // Aim Assist stays out of it
            if (dev.erebus.client.input.HeldView.frame(accumulatedDX, accumulatedDY, inGame)) {
                accumulatedDX = 0;
                accumulatedDY = 0;
            }
            if (!MouseSim.active()) {
                // Silent Aura's turn is Aim Assist's pull, frame by frame: it turns your player behind the held view
                double[] s = dev.erebus.client.module.combat.SilentAura.frameDelta();
                if (s != null) {
                    accumulatedDX += s[0];
                    accumulatedDY += s[1];
                } else {
                    erebus$glide(0, 0); // the held view took the player's own movement
                }
                return;
            }
        }
        // your hand on the mouse, however little of it may count below
        boolean moved = accumulatedDX != 0 || accumulatedDY != 0;
        if (inGame && !heldView) {
            // a module may let only a share of your own movement count; everything below reckons with what is left,
            // as that is what the game will apply
            double[] mine = MouseSim.sharedHand(accumulatedDX, accumulatedDY);
            accumulatedDX = mine[0];
            accumulatedDY = mine[1];
        }
        if (!MouseSim.active()) { // nothing is turning the camera: Aim Assist may add its pull to your own movement
            // HardLock takes the camera itself: its counts are the whole delta, so the player's own hand is ignored
            double[] lock = dev.erebus.client.module.blatant.HardLock.frameDelta();
            if (lock != null) {
                accumulatedDX = lock[0];
                accumulatedDY = lock[1];
                return;
            }
            double[] a = dev.erebus.client.module.combat.AimAssist.frameDelta(accumulatedDX, accumulatedDY);
            if (a != null) {
                accumulatedDX += a[0];
                accumulatedDY += a[1];
            } else {
                erebus$glide(accumulatedDX, accumulatedDY);
            }
            return;
        }
        // the player took the mouse back, unless it is held still for the module that is looking back, or the look back
        // goes along with their hand
        boolean carried = false;
        if (MouseSim.returning() && moved && !dev.erebus.client.input.InputFreeze.active()) {
            carried = MouseSim.carryReturn(accumulatedDX, accumulatedDY);
            if (!carried) {
                MouseSim.stop();
                return;
            }
        }
        if (inGame) dev.erebus.client.input.CameraGuard.watch(handX, handY);
        boolean held = MouseSim.holdingCamera();
        // the player's own counts for this frame go in too: the synthetic step is measured after them so the two never
        // overshoot each other
        double[] pending = MouseSim.pendingHand(accumulatedDX, accumulatedDY, held,
                carried || dev.erebus.client.input.HeldView.syncing());
        double[] d = MouseSim.frameDelta(pending[0], pending[1]);
        if (d == null) return;
        // check again: if the held turn stopped inside frameDelta (arrival, stale turn), this frame's own movement
        // was not counted in the step and belongs to the player again instead of being dropped
        if (MouseSim.holdingCamera()) { // the player's own movement would fight the turn
            accumulatedDX = 0;
            accumulatedDY = 0;
        }
        accumulatedDX += d[0];
        accumulatedDY += d[1];
    }

    /** What the hand does between two turns of a module that is still working ({@link MouseSim#glide}). */
    @org.spongepowered.asm.mixin.Unique
    private void erebus$glide(double handX, double handY) {
        double[] g = MouseSim.glideDelta(handX, handY);
        if (g != null) {
            accumulatedDX += g[0];
            accumulatedDY += g[1];
        }
    }
}
