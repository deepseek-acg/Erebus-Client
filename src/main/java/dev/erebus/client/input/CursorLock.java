package dev.erebus.client.input;

import dev.erebus.client.module.Module;
import net.minecraft.client.Minecraft;

/**
 * Who is keeping the mouse cursor in place. In a screen the cursor follows the player's mouse, which is a problem for a
 * module that moves it to press a particular slot: a twitch between the move and the key press can drag the hover onto
 * another slot, and the press then lands on the wrong item. A module that works in a screen takes the lock while it
 * does; until it lets go, a move that would take the cursor off the spot it put it on is undone (the pointer is put
 * back) and the game is not told about it, while the module's own moves follow the lock. The cursor can be put back
 * where the player had it before the lock is released.
 */
public final class CursorLock {
    /** No single move takes this long: a lock still held after it was leaked by a failing module. */
    private static final long MAX_HOLD_MS = 5_000;

    private static Object owner;
    private static long takenAt;
    private static double x, y; // window pixels, the units the mouse handler works in
    /** How many times the lock has been taken: a release waiting for the owner's input only lets go of its own take. */
    private static int taken;

    private CursorLock() {
    }

    /** Keeps the cursor where it is now for {@code who}. */
    public static void take(Object who) {
        Minecraft mc = Minecraft.getInstance();
        owner = who;
        taken++;
        takenAt = System.currentTimeMillis();
        var handler = (dev.erebus.client.mixin.MouseHandlerAccess) mc.mouseHandler;
        x = handler.erebus$xpos();
        y = handler.erebus$ypos();
    }

    /**
     * Lets go, once the owner's cursor moves and presses still waiting for their sub-tick moment have gone out
     * ({@link Jitter#after}): released before them, a twitch of the player's mouse could take the hover off the slot.
     */
    public static void release(Object who) {
        int at = taken;
        Jitter.after(() -> {
            // a take since then (the next move's) is a new lock, not the one this release was for
            if (owner == who && taken == at) owner = null;
        });
    }

    /** The lock's owner moved the cursor itself: the new spot is the one to keep. Called by {@link InputSim}. */
    static void moved(double windowX, double windowY) {
        if (owner == null) return;
        x = windowX;
        y = windowY;
    }

    /**
     * Called by the mouse handler before it handles a move. While the lock is held, a move that would take the cursor
     * off the locked spot is undone and not handled. False for the lock owner's own moves (and for tiny rounding
     * differences), which go through as usual.
     */
    public static boolean hold(long window, double windowX, double windowY) {
        if (owner == null) return false;
        // only a module working in a container screen pins the cursor: in game (or any other screen) the mouse is
        // always the player's, so a lock that outlives its screen can never freeze the camera or a menu
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) || mc.mouseHandler.isMouseGrabbed()) {
            return false;
        }
        // nor does it outlive its module: an exception between take and release would otherwise pin the cursor in every
        // inventory for the rest of the session
        if (System.currentTimeMillis() - takenAt > MAX_HOLD_MS || owner instanceof Module m && !m.isEnabled()) {
            owner = null;
            return false;
        }
        if (Math.abs(windowX - x) < 0.01 && Math.abs(windowY - y) < 0.01) return false;
        if (window != Minecraft.getInstance().getWindow().handle()) return false;
        org.lwjgl.sdl.SDLMouse.SDL_WarpMouseInWindow(window, (float) x, (float) y);
        return true;
    }

    /** Who holds it, by name when it's a module (for the terminal's locks command); null when nobody. */
    public static String holderName() {
        Object o = owner;
        if (o == null) return null;
        return o instanceof Module m ? m.name : o.getClass().getSimpleName();
    }
}
