package dev.erebus.client.input;

import dev.erebus.client.setting.KeybindSetting;
import org.junit.jupiter.api.Test;
import com.mojang.blaze3d.platform.InputConstants;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: unknown keys and the game's debug modifier combos never reach Erebus keybinds. */
class KeyGuardTest {
    @Test
    void unknownKeysDoNotReachKeyHandlers() {
        assertFalse(KeyGuard.dispatch(InputConstants.UNKNOWN.getValue(), false, false));
        assertFalse(KeyGuard.dispatch(0, false, false));
    }

    @Test
    void debugModifierAndItsCombosDoNotReachKeyHandlers() {
        assertFalse(KeyGuard.dispatch(InputConstants.KEY_F3, false, true)); // the modifier itself
        assertFalse(KeyGuard.dispatch(InputConstants.KEY_B, true, false)); // F3+B, hitboxes
        assertFalse(KeyGuard.dispatch(InputConstants.KEY_G, true, false)); // F3+G, chunk borders
        assertFalse(KeyGuard.dispatch(InputConstants.KEY_F6, true, false)); // F3+F6, debug options
    }

    @Test
    void ordinaryKeysStillReachKeyHandlers() {
        assertTrue(KeyGuard.dispatch(InputConstants.KEY_B, false, false));
        assertTrue(KeyGuard.dispatch(InputConstants.KEY_F6, false, false));
        assertTrue(KeyGuard.dispatch(InputConstants.KEY_F1, false, false));
    }

    @Test
    void unknownAndDebugKeysCannotBeBound() {
        assertFalse(KeyGuard.canBind(InputConstants.UNKNOWN.getValue(), InputConstants.KEY_F3, InputConstants.KEY_F3));
        assertFalse(KeyGuard.canBind(InputConstants.KEY_F3, InputConstants.KEY_F3, InputConstants.KEY_F3));
        assertFalse(KeyGuard.canBind(InputConstants.KEY_F1, InputConstants.KEY_F3, InputConstants.KEY_F1)); // overlay moved to F1
        assertTrue(KeyGuard.canBind(InputConstants.KEY_B, InputConstants.KEY_F3, InputConstants.KEY_F3));
        assertTrue(KeyGuard.canBind(InputConstants.KEY_F6, InputConstants.KEY_F3, InputConstants.KEY_F3));
        assertTrue(KeyGuard.canBind(InputConstants.KEY_RSHIFT, KeybindSetting.NONE, KeybindSetting.NONE));
    }
}
