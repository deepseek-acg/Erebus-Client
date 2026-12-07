package dev.erebus.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.module.Module;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Keeps the player's own slot input off an inventory a module is working in.
 *
 * <p>In an open inventory the number keys, the swap-hands key, drop and pick act on whatever slot the cursor is over,
 * and a click picks it up. When a module opens the inventory mid-fight (Auto Totem fetching a totem, Auto Pot fetching
 * potions), the cursor is over a slot of the module's choosing, first the middle of the screen (the top inventory row),
 * then the item it came for, and the player is still playing: pressing 3 to pull the sword out of slot 3 would swap the
 * sword into that inventory slot instead, and a click would pick the totem up. While a module holds the guard, those
 * keys and the mouse buttons don't reach the inventory. A number key pressed meanwhile is remembered and handed back
 * on release, so the module can pick that slot once the inventory has closed, which is what the player meant by it.
 *
 * <p>Closing keys (Escape, the inventory key) still go through: closing is always safe, and the module stops when its
 * inventory is gone. The module's own presses ({@link InputSim#pressInScreen}) go through too.
 */
public final class SlotGuard {
    /** No module's work takes this long: a guard still held after it was leaked by a failing module. */
    private static final long MAX_HOLD_MS = 10_000;

    private static Object owner;
    private static int pick = -1;
    private static long takenAt;

    private SlotGuard() {
    }

    /** Keeps the player's slot input off the inventory for {@code who} until {@link #release}. */
    public static void take(Object who) {
        if (owner != who) pick = -1;
        owner = who;
        takenAt = System.currentTimeMillis();
    }

    /**
     * Lets the player's input through again. Returns the hotbar slot (0-8) of the last number key the player pressed
     * while it was held, or -1: the module picks it once no screen is open.
     */
    public static int release(Object who) {
        if (owner != who) return -1;
        owner = null;
        int p = pick;
        pick = -1;
        return p;
    }

    private static boolean guarding() {
        if (owner == null) return false;
        Minecraft mc = Minecraft.getInstance();
        // a guard never outlives its module: an exception between take and release would otherwise eat the player's
        // number keys and clicks in every inventory for the rest of the session
        if (mc.player == null || System.currentTimeMillis() - takenAt > MAX_HOLD_MS
                || owner instanceof Module m && !m.isEnabled()) {
            owner = null;
            pick = -1;
            return false;
        }
        // only the player's own inventory: both users open it by that key, no other container is theirs to block
        return !InputSim.simulating() && mc.screen instanceof InventoryScreen;
    }

    /** Called by the keyboard handler first: true holds the key back from the screen. */
    public static boolean blocksKey(long window, int action, KeyEvent event) {
        if (!guarding() || window != Minecraft.getInstance().getWindow().handle()) return false;
        var o = Minecraft.getInstance().options;
        for (int i = 0; i < 9; i++) {
            if (o.keyHotbarSlots[i].matches(event)) {
                if (action == GLFW.GLFW_PRESS) pick = i;
                return true;
            }
        }
        return o.keySwapOffhand.matches(event) || o.keyDrop.matches(event) || o.keyPickItem.matches(event);
    }

    /**
     * Called by the mouse handler first: true holds the button back. Every button, pressed or let go: a press picks up
     * or swaps, and a release can finish a double-click (gathering a stack) or a drag.
     */
    public static boolean blocksButton(long window, int button, int action) {
        if (!guarding() || window != Minecraft.getInstance().getWindow().handle()) return false;
        var o = Minecraft.getInstance().options;
        for (int i = 0; i < 9; i++) {
            if (action == GLFW.GLFW_PRESS && boundToButton(o.keyHotbarSlots[i], button)) pick = i;
        }
        return true;
    }

    private static boolean boundToButton(KeyMapping mapping, int button) {
        InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(mapping);
        return key != null && key.getType() == InputConstants.Type.MOUSE && key.getValue() == button;
    }

    /** Who holds it, by name when it's a module (for the terminal's locks command); null when nobody. */
    public static String holderName() {
        Object o = owner;
        if (o == null) return null;
        return o instanceof Module m ? m.name : o.getClass().getSimpleName();
    }
}
