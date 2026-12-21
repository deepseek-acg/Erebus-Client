package dev.erebus.client.input;

import dev.erebus.client.setting.KeybindSetting;

/**
 * Pure: whether a key press in game should reach Erebus's own key handlers (module keybinds, macros, module sets).
 */
public final class KeyGuard {
    private KeyGuard() {
    }

    /**
     * False for a key the window cannot name (GLFW_KEY_UNKNOWN is -1, the same value as an unbound keybind: every
     * unbound module would match it), and false while a game debug key is held or the press is that debug key itself
     * (the debug modifier and the debug overlay key, both F3 by default), so debug combos such as F3+B and F3+F6 only
     * do the game's own debug action.
     */
    public static boolean dispatch(int key, boolean debugKeyDown, boolean debugKeyPressed) {
        return KeybindSetting.isBindable(key) && !debugKeyDown && !debugKeyPressed;
    }

    /**
     * Whether the keybind buttons should take {@code key}. Unknown keys and the game's debug modifier or debug overlay
     * key are refused: the first would store -1 (the unbound value), and the others would make a bind that
     * {@link #dispatch} never lets through.
     */
    public static boolean canBind(int key, int debugModifierKey, int debugOverlayKey) {
        return KeybindSetting.isBindable(key) && key != debugModifierKey && key != debugOverlayKey;
    }
}
