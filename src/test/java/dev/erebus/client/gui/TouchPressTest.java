package dev.erebus.client.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TouchPressTest {
    private static final TouchPress.Grip NOTHING = (x, y, sideways) -> false;
    private static final TouchPress.Grip SLIDER = (x, y, sideways) -> sideways;
    private final TouchPress touch = new TouchPress();

    @Test
    void aTapThatWandersALittleIsATap() {
        touch.down(10, 10, 0);
        assertEquals(TouchPress.Move.WAIT, touch.move(13, 12, SLIDER));
        assertFalse(touch.longPress(TouchPress.HOLD_MS - 1));
        assertEquals(TouchPress.Up.TAP, touch.up());
        assertFalse(touch.active());
    }

    @Test
    void aRestingFingerIsOneRightClickAndNoTap() {
        touch.down(10, 10, 0);
        assertTrue(touch.longPress(TouchPress.HOLD_MS));
        assertFalse(touch.longPress(TouchPress.HOLD_MS * 2));
        assertEquals(TouchPress.Move.IGNORE, touch.move(90, 90, SLIDER));
        assertEquals(TouchPress.Up.NOTHING, touch.up());
    }

    @Test
    void movingOffNothingScrolls() {
        touch.down(10, 100, 0);
        assertEquals(TouchPress.Move.SCROLL, touch.move(10, 90, NOTHING));
        assertEquals(-10, touch.scrolled(90));
        assertEquals(TouchPress.Move.SCROLL, touch.move(10, 70, NOTHING));
        assertEquals(-20, touch.scrolled(70));
        assertFalse(touch.longPress(TouchPress.HOLD_MS * 2));
        assertEquals(TouchPress.Up.NOTHING, touch.up());
    }

    @Test
    void aSliderMovesSidewaysAndLetsAListScroll() {
        touch.down(10, 10, 0);
        assertEquals(TouchPress.Move.GRAB, touch.move(20, 11, SLIDER));
        assertEquals(TouchPress.Move.DRAG, touch.move(30, 40, SLIDER));
        assertEquals(TouchPress.Up.DROP, touch.up());
        touch.down(10, 10, 0);
        assertEquals(TouchPress.Move.SCROLL, touch.move(11, 20, SLIDER));
    }
}
