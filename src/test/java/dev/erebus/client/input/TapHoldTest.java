package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TapHoldTest {
    private final TapHold taps = new TapHold();

    @Test
    void everyTapFlipsItsOwnKey() {
        assertTrue(taps.tap(5));
        assertTrue(taps.held(5));
        assertFalse(taps.held(6));
        assertFalse(taps.tap(5));
        assertFalse(taps.held(5));
    }

    @Test
    void aKeyNothingUsesAnymoreIsLetGo() {
        taps.tap(5);
        taps.tap(6);
        taps.keep(k -> k == 6);
        assertFalse(taps.held(5));
        assertTrue(taps.held(6));
        taps.clear();
        assertFalse(taps.held(6));
    }
}
