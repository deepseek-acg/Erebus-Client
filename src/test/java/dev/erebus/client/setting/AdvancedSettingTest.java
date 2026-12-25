package dev.erebus.client.setting;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A minor setting is hidden and safe while Advanced mode is off, and keeps what was set for when it is on. */
class AdvancedSettingTest {
    private boolean advancedOn;

    @AfterEach
    void restore() {
        Setting.advancedMode(() -> true);
    }

    @Test
    void offUsesTheSafeValueAndKeepsTheChosenOne() {
        Setting.advancedMode(() -> advancedOn);
        NumberSetting minor = new NumberSetting("Jitter", 5, 0, 20, 1).advanced();
        NumberSetting main = new NumberSetting("Range", 3, 0, 6, 0.5);
        minor.set(17.0);
        main.set(5.0);

        assertEquals(5, minor.get());
        assertEquals(5, minor.intValue());
        assertEquals(17, minor.chosen());
        assertEquals(17, minor.toJson().getAsDouble(), "the chosen value is what is saved");
        assertFalse(minor.isVisible());
        assertEquals(5, main.get());
        assertTrue(main.isVisible());

        advancedOn = true;
        assertEquals(17, minor.get());
        assertTrue(minor.isVisible());
    }

    @Test
    void aSafeValueOtherThanTheDefault() {
        Setting.advancedMode(() -> advancedOn);
        RangeSetting delay = new RangeSetting("Delay", "", 0, 50, 0, 500, 10)
                .advanced(new RangeSetting.Range(100, 150));
        BoolSetting log = new BoolSetting("Log", true).advanced(false);
        ModeSetting mode = new ModeSetting("Mode", "", "A", "A", "B").advanced();
        mode.set("B");

        assertEquals(100, delay.low());
        assertEquals(150, delay.highInt());
        assertFalse(log.get());
        assertTrue(mode.is("A"));
        assertEquals("B", mode.toJson().getAsString());
    }

    @Test
    void aHiddenSettingStaysHiddenWithAdvancedModeOn() {
        BoolSetting on = new BoolSetting("On", false);
        NumberSetting minor = new NumberSetting("Speed", 1, 0, 2, 0.1).visibleWhen(on::get);
        minor.advanced();
        assertFalse(minor.isVisible());
        on.set(true);
        assertTrue(minor.isVisible());
    }
}
