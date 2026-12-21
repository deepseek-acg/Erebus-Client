package dev.erebus.client.setting;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: a number setting whose default changed loads a config saved on an old default as the new one. */
class NumberSettingTest {

    @Test
    void aSavedFormerDefaultLoadsAsTheNewOne() {
        NumberSetting s = new NumberSetting("Curve", "How much the turn path bows to the side.", 0.18, 0, 0.6, 0.02)
                .formerDefault(0.08, 0.1);
        s.fromJson(new JsonPrimitive(0.08));
        assertEquals(0.18, s.get().doubleValue(), 1e-9);
        s.fromJson(new JsonPrimitive(0.1));
        assertEquals(0.18, s.get().doubleValue(), 1e-9);
        // anything else was picked, and stays
        s.fromJson(new JsonPrimitive(0.3));
        assertEquals(0.3, s.get().doubleValue(), 1e-9);
        s.fromJson(new JsonPrimitive(0.14));
        assertEquals(0.14, s.get().doubleValue(), 1e-9);
    }
}
