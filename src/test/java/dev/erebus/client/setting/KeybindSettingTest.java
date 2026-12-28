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
}
