package dev.erebus.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;

import dev.erebus.client.Erebus;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatches module keybinds and macro keys while playing (no screen open), and keeps the player's slot keys off an
 * inventory a module is working in ({@link dev.erebus.client.input.SlotGuard}).
 */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    // before anything can cancel the event: a release that is missed would leave the key held
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void erebus$followHeld(long window, int action, KeyEvent event, CallbackInfo ci) {
        dev.erebus.client.input.PlayerKeys.keySent(event.key(), action);
    }

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void erebus$guardSlots(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (dev.erebus.client.input.SlotGuard.blocksKey(window, action, event)) ci.cancel();
    }

    // a layout can be picked with the inventory open too, where no other Erebus key does anything. The press ends here:
    // it may close the inventory, and would then count once more as one made while playing
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void erebus$layoutKey(long window, int action, KeyEvent event, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (action != InputConstants.PRESS || window != mc.getWindow().handle()) return;
        if (!(mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) return;
        if (dev.erebus.client.input.InputSim.simulating()) return;
        if (dev.erebus.client.module.player.InventoryManager.onKey(event.key())) ci.cancel();
    }

    @Inject(method = "keyPress", at = @At("HEAD"))
    private void erebus$onKeyPress(long window, int action, KeyEvent event, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (action == InputConstants.PRESS && mc.gui.screen() == null && window == mc.getWindow().handle()) {
            var options = mc.options;
            boolean debugDown = options != null
                    && (options.keyDebugModifier.isDown() || options.keyDebugOverlay.isDown());
            boolean debugKey = options != null
                    && (options.keyDebugModifier.matches(event) || options.keyDebugOverlay.matches(event));
            // unknown keys (some Fn and media keys arrive as -1, the unbound value) and the game's debug combos are not
            // Erebus keybinds; debug combos must never toggle modules, macros or sets behind the debug action
            if (!dev.erebus.client.input.KeyGuard.dispatch(event.key(), debugDown, debugKey)) return;
            Erebus.modules().onKey(event.key());
            dev.erebus.client.input.PlayerKeys.tapped(event.key()); // a hold key, with Tap to hold on
            dev.erebus.client.macro.Macros.onKey(event.key()); // the player's own macros, on their own keys
            dev.erebus.client.module.player.InventoryManager.onKey(event.key()); // a saved layout's key
            dev.erebus.client.sets.ModuleSets.onKey(event.key()); // the module sets' cycle key and each set's own key
            // a press that is being dropped (InputFreeze) switches and hits nothing
            if (mc.player != null && !dev.erebus.client.input.InputFreeze.active()) {
                var hotbar = mc.options.keyHotbarSlots;
                for (int i = 0; i < hotbar.length; i++) {
                    // the player reaching for another slot (InputSim's own presses never come this way); the key of the
                    // slot already in hand switches nothing
                    if (hotbar[i].matches(event)) {
                        if (i != mc.player.getInventory().getSelectedSlot()) dev.erebus.client.input.PlayerActs.noteSlot(i);
                        break;
                    }
                }
                // the player's own hit, with attack bound to a key
                if (mc.options.keyAttack.matches(event)) {
                    dev.erebus.client.input.PlayerActs.noteAttack();
                    dev.erebus.client.module.combat.BlockHit.manualAttackPressed();
                }
            }
        }
    }
}
