package dev.erebus.client.gui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TouchTest {
    @Test
    void knowsAPhoneByItsLauncher() {
        assertTrue(Touch.phone("Android-14", List.of()));
        assertTrue(Touch.phone("5.10", List.of("HOME", "POJAV_NATIVEDIR")));
        assertTrue(Touch.phone(null, List.of("ANDROID_ROOT")));
    }

    @Test
    void aComputerIsNoPhone() {
        assertFalse(Touch.phone("10.0", List.of("PATH", "APPDATA")));
        assertFalse(Touch.phone("6.18", List.of("HOME", "ANDROID_HOME"))); // the Android SDK on a computer
        assertFalse(Touch.phone(null, List.of()));
    }
}
