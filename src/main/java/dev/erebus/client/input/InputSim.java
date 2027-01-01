package dev.erebus.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.bot.Feet;
import dev.erebus.client.mixin.KeyMappingAccess;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Key presses as if they came from the keyboard or mouse. A click is queued on the key's binding and the game
 * handles it in its own input step, with its own crosshair and its own packets.
 */
public final class InputSim {
    private InputSim() {
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    /** One press of a binding (handled by the game later this tick). False if the binding has no key. */
    public static boolean click(KeyMapping mapping) {
        // the game only reads key presses with no screen open; one queued now would fire whenever the screen closes,
        // at whatever is in hand and under the crosshair by then
        if (mc().gui.screen() != null) return false;
        InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mapping);
        if (key == null || key.equals(InputConstants.UNKNOWN)) return false;
        KeyMapping.click(key);
        if (mapping == mc().options.keyAttack) {
            simulatedAttacks++;
            attackClicks++;
        }
        return true;
    }

    /** Attack clicks simulated input has queued since the client tick began (see {@link #beginTick}). */
    private static int simulatedAttacks;

    /**
     * Attack clicks simulated input has queued in all. The per-tick count above is only right for a module that ticks
     * after the one that clicked; a module that ticks before it reads this and compares with the count it saw last tick.
     */
    private static int attackClicks;

    /** How many attack clicks simulated input has queued in all, from any module or macro. */
    public static int attackCount() {
        return attackClicks;
    }

    /** Starts a client tick: attack clicks simulated from here on are counted, so a module can tell them from the player's own. */
    public static void beginTick() {
        simulatedAttacks = 0;
        // only here, between ticks: a pick's number key is handled later in the tick it was pressed in, so until then
        // the slot in hand differs from the pick without the player having changed anything
        int sel = selectedSlot();
        if (sel >= 0 && sel != pickedSlot) pickInHand = false;
        notePlayerSlot();
        HotbarUse.tick();
        int back = SLOT_RETURN.due(mc().gui.screen() != null, mc().player == null ? -1 : selectedSlot());
        if (back >= 0) selectSlot(back);
    }

    /** How many attack clicks a macro or a module has queued since the client tick began. */
    public static int simulatedAttacks() {
        return simulatedAttacks;
    }

    /** Right mouse button: use the held item on whatever the crosshair is on. */
    public static boolean use() {
        return click(mc().options.keyUse);
    }

    /** Whether a use, attack or hotbar-slot press is queued for this tick and not handled yet. */
    public static boolean clickOrSlotQueued() {
        var o = mc().options;
        if (((KeyMappingAccess) o.keyUse).erebus$clickCount() != 0
                || ((KeyMappingAccess) o.keyAttack).erebus$clickCount() != 0) return true;
        return slotKeyQueued();
    }

    /** Whether a hotbar-slot press is queued for this tick and not handled yet. */
    public static boolean slotKeyQueued() {
        for (KeyMapping k : mc().options.keyHotbarSlots) {
            if (((KeyMappingAccess) k).erebus$clickCount() != 0) return true;
        }
        return false;
    }

    /** The slot the simulated input picked last, and how many picks it has made: a module's own swap-back is not the
     * player switching slots. */
    private static int pickedSlot = -1;
    private static int pickCount;
    /** The last slot the player had herself, not one a module picked for a click or a throw. */
    private static int playerSlot = -1;
    /**
     * Whether the slot of the last pick has been in hand at every tick since. Once the player had another one it is
     * theirs again, also when they come back to it: a swap back to their sword, then their own 3 and 1, leaves the 1
     * as theirs, not the 3.
     */
    private static boolean pickInHand;

    /** Notes the player's own slot when the current one did not come from a simulated pick. */
    private static void notePlayerSlot() {
        int sel = selectedSlot();
        if (sel >= 0 && (sel != pickedSlot || !pickInHand)) playerSlot = sel;
    }

    /**
     * The last hotbar slot the player had herself: what a catch that takes over from another module's picked slot (a
     * potion or an obsidian pick, say) puts back when it is done.
     */
    public static int playerSlot() {
        notePlayerSlot();
        int sel = selectedSlot();
        return playerSlot >= 0 ? playerSlot : sel;
    }

    /**
     * Whether another module, and not the player, is why the slot in hand isn't the one {@code who} picked
     * ({@code ours}): it has the hands now, is giving them back this tick, or left its own pick in them. What
     * {@code who} remembers of the player's slot still holds then.
     */
    public static boolean slotLent(Object who, int ours) {
        int sel = selectedSlot();
        return LentHand.lent(sel, ours, InputLock.heldByOther(who), slotKeyQueued(), pickInHand && sel == pickedSlot);
    }

    /**
     * The slot a module that is about to pick its own should give back afterwards. {@code taken} says whether it took
     * the hands from another module: then that one's item is in them, and it is the player's own slot that counts.
     */
    public static int slotToGiveBack(boolean taken) {
        return LentHand.giveBack(taken, selectedSlot(), playerSlot());
    }

    /**
     * Picks a hotbar slot by pressing its number key. If that key is unbound, selects the slot the way the scroll
     * wheel does. Either way the game sends the slot change itself.
     *
     * <p>With infinite materials (creative) the slot is always set directly: there a number key pressed while the
     * "Save/Load Hotbar Activator" (C / X by default, or whatever shares their key, such as a module's bind) is down
     * saves or loads a whole hotbar instead of selecting the slot, and loading an empty saved row wipes the real one.
     * The click is only read later in the tick, so checking the activators now wouldn't be enough.
     */
    public static void selectSlot(int slot) {
        if (mc().player == null || mc().gui.screen() != null || mc().player.getInventory().getSelectedSlot() == slot) return;
        notePlayerSlot();
        if (mc().player.hasInfiniteMaterials() || !click(mc().options.keyHotbarSlots[slot])) {
            mc().player.getInventory().setSelectedSlot(slot);
        }
        pickedSlot = slot;
        pickInHand = true;
        pickCount++;
    }

    /**
     * Gives the player's slot back from a module that is being switched off: at once, or when the menu it was switched
     * off from closes, since {@link #selectSlot} does nothing in a screen.
     */
    public static void returnSlot(int slot) {
        if (mc().player == null) return;
        if (mc().gui.screen() == null) selectSlot(slot);
        else SLOT_RETURN.owe(slot, selectedSlot());
    }

    /**
     * Turns the hotbar selection to a slot the way the scroll wheel does: at once, between ticks, rather than in the
     * game's input step the way a number key is. {@code MouseHandler.onScroll} sets the selected slot the moment the
     * wheel turns, and the game sends the slot itself the next time it checks ({@code ensureHasSentCarriedItem}).
     *
     * <p>That timing is the point: a slot picked this way is already in hand for this tick's crosshair pick, which
     * the game makes before it handles the number keys. Spear Swap uses it to have a spear's reach picked with, then
     * the weapon's number key in the same input step. Not in a screen, where the wheel scrolls the screen instead.
     */
    public static boolean scrollTo(int slot) {
        if (mc().player == null || mc().gui.screen() != null || slot < 0 || slot > 8) return false;
        if (mc().player.getInventory().getSelectedSlot() == slot) return true;
        notePlayerSlot();
        mc().player.getInventory().setSelectedSlot(slot);
        pickedSlot = slot;
        pickInHand = true;
        pickCount++;
        return true;
    }

    /** Whether a hotbar slot's number key is bound, so {@link #selectSlot} presses it rather than scrolling. */
    public static boolean slotKeyBound(int slot) {
        if (slot < 0 || slot > 8) return false;
        InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mc().options.keyHotbarSlots[slot]);
        return key != null && !key.equals(InputConstants.UNKNOWN);
    }

    /** How many hotbar picks the simulated input has made (see {@link #selectSlot}). */
    public static int pickCount() {
        return pickCount;
    }

    /** The slot of the last pick, -1 before any. */
    public static int pickedSlot() {
        return pickedSlot;
    }

    public static int selectedSlot() {
        return mc().player == null ? -1 : mc().player.getInventory().getSelectedSlot();
    }

    private static final KeyHold HOLD = new KeyHold(Feet::keySet);
    private static final SlotReturn SLOT_RETURN = new SlotReturn();

    /** Holds a key or lets go of it for a module, with the game's toggle options on or off (see {@link KeyHold}). */
    public static void setKey(KeyMapping mapping, boolean down) {
        HOLD.set(mapping, toggles(mapping), down);
    }

    /** Gives a key a module held (or held up) back to the player. In a screen every key is up until it closes. */
    public static void handBack(KeyMapping mapping) {
        HOLD.handBack(mapping, toggles(mapping), mc().gui.screen() == null && heldPhysically(mapping));
    }

    /** Whether one of the game's toggle options makes this key stay down after a press. */
    private static boolean toggles(KeyMapping mapping) {
        var o = mc().options;
        return mapping == o.keyShift ? o.toggleCrouch().get() : mapping == o.keySprint ? o.toggleSprint().get()
                : mapping == o.keyUse ? o.toggleUse().get() : mapping == o.keyAttack && o.toggleAttack().get();
    }

    /** Whether the player is attacking by their own key: held down for real, or on with the game's Toggle Attack. */
    public static boolean attackHeldPhysically() {
        KeyMapping key = mc().options.keyAttack;
        return HOLD.wanted(key, toggles(key), heldPhysically(key));
    }

    /** Holds or lets go of the sneak key, as if it were pressed on the keyboard. */
    public static void sneak(boolean down) {
        setKey(mc().options.keyShift, down);
    }

    /**
     * Whether the sneak key is down. False before the game has created its options: the config turns saved modules on
     * during mod start-up, before that, and their {@code onEnable} may already ask.
     */
    public static boolean sneakKeyDown() {
        return mc().options != null && mc().options.keyShift.isDown();
    }

    /**
     * Whether the player is sneaking by their own key, whatever a module does with it: held down for real, or switched
     * on with the game's Toggle Sneak.
     */
    public static boolean sneakHeldPhysically() {
        if (mc().options == null || mc().getWindow() == null) return false;
        KeyMapping key = mc().options.keyShift;
        return HOLD.wanted(key, toggles(key), heldPhysically(key));
    }

    /** Whether the player is physically holding a binding's key, whatever its simulated state says. */
    public static boolean heldPhysically(KeyMapping mapping) {
        // No binding or no window yet (a module turned on by the config during start-up): nothing can be held.
        if (mapping == null || mc().getWindow() == null) return false;
        InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mapping);
        if (key == null || key.equals(InputConstants.UNKNOWN)) return false;
        if (key.getType() == InputConstants.Type.MOUSE) {
            return PlayerKeys.mouseDown(key.getValue());
        }
        if (key.getType() != InputConstants.Type.KEYBOARD) return mapping.isDown();
        return PlayerKeys.keyDown(key.getValue());
    }

    // ---------------------------------------------------------------- inside screens (inventory)

    /**
     * Presses and lets go of a binding's key through the game's own key or mouse-button handler, so an open screen
     * gets it exactly as if it came from the keyboard or mouse (the inventory's swap-to-offhand and number keys work
     * on the hovered slot). False if the binding has no key.
     *
     * <p>The press goes out a sub-tick moment later ({@link Jitter#screen}), after any of this tick's earlier cursor
     * moves and presses and before the next tick.
     */
    public static boolean pressInScreen(KeyMapping mapping) {
        InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mapping);
        if (key == null || key.equals(InputConstants.UNKNOWN)) return false;
        Jitter.screen(() -> {
            simulating++; // the module's own press: SlotGuard holds back only the player's
            try {
                pressNow(key);
            } finally {
                simulating--; // a nested press (one that synchronously causes another) must not clear the outer one
            }
        });
        return true;
    }

    /**
     * Closes the open screen the way the player would, with the inventory key, or directly when that key is unbound.
     * The module's screen input still waiting for its sub-tick moment goes out first ({@link Jitter#flush}), so the
     * screen never closes under a press meant for it, and the screen is shut by the time this returns, so what the
     * module does next (the slot back, the keys still held) sees it closed.
     */
    public static void closeScreen() {
        Jitter.flush();
        if (mc().gui.screen() == null) return;
        InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mc().options.keyInventory);
        if (key == null || key.equals(InputConstants.UNKNOWN)) {
            mc().gui.screen().onClose();
            return;
        }
        simulating++;
        try {
            pressNow(key);
        } finally {
            simulating--;
        }
    }

    /** Depth of {@link #pressInScreen}}'s presses being handled right now. */
    private static int simulating;

    /** Whether the key being handled right now is a module's press rather than the player's. */
    public static boolean simulating() {
        return simulating > 0;
    }

    private static boolean pressNow(InputConstants.Key key) {
        long window = mc().getWindow().handle();
        if (key.getType() == InputConstants.Type.MOUSE) {
            var mouse = (dev.erebus.client.mixin.MouseHandlerAccess) mc().mouseHandler;
            var info = new net.minecraft.client.input.MouseButtonInfo(key.getValue(), 0);
            mouse.erebus$onButton(window, info, InputConstants.PRESS);
            mouse.erebus$onButton(window, info, InputConstants.RELEASE);
            return true;
        }
        // keyboard keys are scancodes; the event also carries the keycode (the character-level key SDL reports)
        int scan = key.getValue();
        int keycode = org.lwjgl.sdl.SDLKeyboard.SDL_GetKeyFromScancode(scan, (short) 0, false);
        var kb = (dev.erebus.client.mixin.KeyboardHandlerAccess) mc().keyboardHandler;
        kb.erebus$keyPress(window, InputConstants.PRESS, new net.minecraft.client.input.KeyEvent(scan, keycode, 0, false));
        kb.erebus$keyPress(window, InputConstants.RELEASE, new net.minecraft.client.input.KeyEvent(scan, keycode, 0, false));
        return true;
    }

    /** Where the cursor is, in GUI coordinates (what screens use). */
    public static double[] cursorGui() {
        var w = mc().getWindow();
        return new double[]{mc().mouseHandler.getScaledXPos(w), mc().mouseHandler.getScaledYPos(w)};
    }

    /**
     * Moves the mouse cursor to a point in GUI coordinates: the real cursor is moved, and the game is told the way a
     * mouse movement tells it (so the screen sees the new position at once). With a screen open, the move waits for
     * its sub-tick moment like a key press does.
     */
    public static void moveCursorGui(double gx, double gy) {
        // in step with the module's presses: a move given after a press goes out after it, both a sub-tick moment later
        Jitter.screen(() -> moveCursorNow(gx, gy));
    }

    private static void moveCursorNow(double gx, double gy) {
        var w = mc().getWindow();
        double x = gx * w.getScreenWidth() / w.getGuiScaledWidth(), y = gy * w.getScreenHeight() / w.getGuiScaledHeight();
        CursorLock.moved(x, y); // a locked cursor follows the module that put it there, not the player
        org.lwjgl.sdl.SDLMouse.SDL_WarpMouseInWindow(w.handle(), (float) x, (float) y);
        ((dev.erebus.client.mixin.MouseHandlerAccess) mc().mouseHandler).erebus$onMove(w.handle(), x, y, 0, 0);
    }
}
