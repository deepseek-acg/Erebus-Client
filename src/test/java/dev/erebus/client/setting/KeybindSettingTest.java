package dev.erebus.client.setting;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import com.mojang.blaze3d.platform.InputConstants;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: unknown and invalid key codes are unbound, never a negative key that can match a key press. */
class KeybindSettingTest {
    @Test
    void onlyRealKeysAreBindable() {
        assertTrue(KeybindSetting.isBindable(InputConstants.KEY_F1));
        assertTrue(KeybindSetting.isBindable(InputConstants.KEY_RSHIFT));
        assertFalse(KeybindSetting.isBindable(InputConstants.UNKNOWN.getValue()));
        assertFalse(KeybindSetting.isBindable(0));
        assertFalse(KeybindSetting.isBindable(-5));
    }

    @Test
    void unknownKeysAndBadConfigValuesLoadAsUnbound() {
        KeybindSetting s = new KeybindSetting("Key", InputConstants.KEY_F4);
        assertTrue(s.isBound());

        s.set(InputConstants.UNKNOWN.getValue());
        assertFalse(s.isBound());
        assertEquals(KeybindSetting.NONE, s.get().intValue());

        s.set(InputConstants.KEY_F4);
        s.set(-7);
        assertFalse(s.isBound());
        assertEquals(KeybindSetting.NONE, s.get().intValue());

        s.fromJson(new JsonPrimitive(InputConstants.KEY_F4));
        assertTrue(s.isBound());
        s.fromJson(new JsonPrimitive(-9));
        assertFalse(s.isBound());
        assertEquals(KeybindSetting.NONE, s.get().intValue());
        assertEquals("None", KeybindSetting.keyName(s.get()));
    }

    @Test
    void keysFromReleasedBuildsAreConvertedAndCurrentSdlKeysAreKept() {
        // 1.1.0 was settings version 7 and saved GLFW key codes: GLFW R (82) is SDL scancode 21
        assertEquals(8, KeybindSetting.SDL_KEYS_SINCE, "the first SDL version is past 1.1.0's version 7");
        KeybindSetting s = new KeybindSetting("Key", 0);
        s.fromSaved(new JsonPrimitive(82), 7);
        assertEquals(21, s.get().intValue());
        // a config from this build saves SDL scancodes: they load unchanged
        s.fromSaved(new JsonPrimitive(21), KeybindSetting.SDL_KEYS_SINCE);
        assertEquals(21, s.get().intValue());
    }
}
