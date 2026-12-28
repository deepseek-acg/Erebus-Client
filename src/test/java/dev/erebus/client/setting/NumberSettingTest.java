package dev.erebus.client.setting;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: a number setting whose default changed loads a config saved on an old default as the new one. */
class NumberSettingTest {

    @Test
    void aSavedFormerDefaultLoadsAsTheNewOne() {
        NumberSetting s = new NumberSetting("Curve", "How much the turn path bows to the side.", 0.18, 0, 0.6, 0.02)
                .formerDefault(1, 0.08, 0.1);
        s.fromSaved(new JsonPrimitive(0.08), 0);
        assertEquals(0.18, s.get().doubleValue(), 1e-9);
        s.fromSaved(new JsonPrimitive(0.1), 0);
        assertEquals(0.18, s.get().doubleValue(), 1e-9);
        // anything else was picked, and stays
        s.fromSaved(new JsonPrimitive(0.3), 0);
        assertEquals(0.3, s.get().doubleValue(), 1e-9);
        s.fromSaved(new JsonPrimitive(0.14), 0);
        assertEquals(0.14, s.get().doubleValue(), 1e-9);
    }

    @Test
    void aFineSliderReachesTheSmallestStepAndStopsAtTwoDigits() {
        NumberSetting n = new NumberSetting("Fail chance", 0, 0, 100, 0.0001).unit("%").fine();
        n.set(0.0001);
        assertEquals("0.0001%", n.format());
        assertEquals(0.01, n.fraction(), 1e-9); // a pixel or two into the slider, not a millionth of it
        n.setFraction(0.5);
        assertEquals("13%", n.format()); // 12.5
        n.setFraction(0.2371);
        assertEquals("1.3%", n.format());
        n.setFraction(1);
        assertEquals("100%", n.format());
        n.setFraction(0);
        assertEquals("0%", n.format());
        n.set(12.3456);
        assertEquals("12.3456%", n.format()); // typed, every step counts
    }
}
