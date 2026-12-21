package dev.erebus.client.input;

import dev.erebus.client.setting.KeybindSetting;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: unknown keys and the game's debug modifier combos never reach Erebus keybinds. */
class KeyGuardTest {
    @Test
    void unknownKeysDoNotReachKeyHandlers() {
        assertFalse(KeyGuard.dispatch(GLFW.GLFW_KEY_UNKNOWN, false, false));
        assertFalse(KeyGuard.dispatch(0, false, false));
    }

    @Test
    void debugModifierAndItsCombosDoNotReachKeyHandlers() {
        assertFalse(KeyGuard.dispatch(GLFW.GLFW_KEY_F3, false, true)); // the modifier itself
        assertFalse(KeyGuard.dispatch(GLFW.GLFW_KEY_B, true, false)); // F3+B, hitboxes
        assertFalse(KeyGuard.dispatch(GLFW.GLFW_KEY_G, true, false)); // F3+G, chunk borders
        assertFalse(KeyGuard.dispatch(GLFW.GLFW_KEY_F6, true, false)); // F3+F6, debug options
    }

    @Test
    void ordinaryKeysStillReachKeyHandlers() {
        assertTrue(KeyGuard.dispatch(GLFW.GLFW_KEY_B, false, false));
        assertTrue(KeyGuard.dispatch(GLFW.GLFW_KEY_F6, false, false));
        assertTrue(KeyGuard.dispatch(GLFW.GLFW_KEY_F1, false, false));
    }

    @Test
    void unknownAndDebugKeysCannotBeBound() {
        assertFalse(KeyGuard.canBind(GLFW.GLFW_KEY_UNKNOWN, GLFW.GLFW_KEY_F3, GLFW.GLFW_KEY_F3));
        assertFalse(KeyGuard.canBind(GLFW.GLFW_KEY_F3, GLFW.GLFW_KEY_F3, GLFW.GLFW_KEY_F3));
        assertFalse(KeyGuard.canBind(GLFW.GLFW_KEY_F1, GLFW.GLFW_KEY_F3, GLFW.GLFW_KEY_F1)); // overlay moved to F1
        assertTrue(KeyGuard.canBind(GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_F3, GLFW.GLFW_KEY_F3));
        assertTrue(KeyGuard.canBind(GLFW.GLFW_KEY_F6, GLFW.GLFW_KEY_F3, GLFW.GLFW_KEY_F3));
        assertTrue(KeyGuard.canBind(GLFW.GLFW_KEY_RIGHT_SHIFT, KeybindSetting.NONE, KeybindSetting.NONE));
    }
}
