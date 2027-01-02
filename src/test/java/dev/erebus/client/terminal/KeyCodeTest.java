package dev.erebus.client.terminal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The terminal's key names, as the SDL scancodes 26.4 reports for them. */
class KeyCodeTest {
    @Test
    void lettersAndDigitsAreTheKeysThatTypeThem() {
        assertEquals(4, Commands.keyCode("a"));
        assertEquals(29, Commands.keyCode("Z"));
        assertEquals(30, Commands.keyCode("1"));
        assertEquals(38, Commands.keyCode("9"));
        assertEquals(39, Commands.keyCode("0")); // after the 9, not before the 1
    }

    @Test
    void numpadDigits() {
        assertEquals(89, Commands.keyCode("kp1"));
        assertEquals(97, Commands.keyCode("kp 9"));
        assertEquals(98, Commands.keyCode("kp0"));
    }

    @Test
    void shortNames() {
        assertEquals(229, Commands.keyCode("rshift"));
        assertEquals(41, Commands.keyCode("esc"));
        assertEquals(40, Commands.keyCode("return"));
        assertNull(Commands.keyCode(" "));
    }

    @Test
    void rawKeyNumbers() {
        assertEquals(10, Commands.keyCode("10"));
        assertEquals(229, Commands.keyCode("229"));
        assertNull(Commands.keyCode("999"));
    }
}
