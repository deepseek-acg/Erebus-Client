package dev.erebus.client.gui.style;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Moving through a list with the keyboard. */
class PickTest {
    @Test
    void stepsStayInTheListOrGoRound() {
        assertEquals(1, StyleScreen.step(0, 1, 5));
        assertEquals(0, StyleScreen.step(4, 1, 5));
        assertEquals(4, StyleScreen.step(0, -1, 5));
        assertEquals(0, StyleScreen.step(3, 1, 0));
    }

    /** A page down at the end stops there instead of starting over. */
    @Test
    void longStepsStopAtTheEnds() {
        assertEquals(4, StyleScreen.step(2, 10, 5));
        assertEquals(0, StyleScreen.step(2, -10, 5));
        assertEquals(4, StyleScreen.step(4, 10, 5));
    }
}
