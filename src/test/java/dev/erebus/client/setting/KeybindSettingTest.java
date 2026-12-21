package dev.erebus.client.setting;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: unknown and invalid key codes are unbound, never a negative key that can match a key press. */
class KeybindSettingTest {
    @Test
    void onlyRealKeysAreBindable() {
        assertTrue(KeybindSetting.isBindable(GLFW.GLFW_KEY_F1));
        assertTrue(KeybindSetting.isBindable(GLFW.GLFW_KEY_RIGHT_SHIFT));
        assertFalse(KeybindSetting.isBindable(GLFW.GLFW_KEY_UNKNOWN));
        assertFalse(KeybindSetting.isBindable(0));
        assertFalse(KeybindSetting.isBindable(-5));
    }

    @Test
    void unknownKeysAndBadConfigValuesLoadAsUnbound() {
        KeybindSetting s = new KeybindSetting("Key", GLFW.GLFW_KEY_F4);
        assertTrue(s.isBound());

        s.set(GLFW.GLFW_KEY_UNKNOWN);
        assertFalse(s.isBound());
        assertEquals(KeybindSetting.NONE, s.get().intValue());

        s.set(GLFW.GLFW_KEY_F4);
        s.set(-7);
        assertFalse(s.isBound());
        assertEquals(KeybindSetting.NONE, s.get().intValue());

        s.fromJson(new JsonPrimitive(GLFW.GLFW_KEY_F4));
        assertTrue(s.isBound());
        s.fromJson(new JsonPrimitive(-9));
        assertFalse(s.isBound());
        assertEquals(KeybindSetting.NONE, s.get().intValue());
        assertEquals("None", KeybindSetting.keyName(s.get()));
    }
}
