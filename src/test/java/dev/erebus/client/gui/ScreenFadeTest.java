package dev.erebus.client.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScreenFadeTest {
    @Test
    void onlyTheAlphaGoesDown() {
        assertEquals(0x80FF8040, ScreenFade.fade(0xFFFF8040, 0.5f, false));
        assertEquals(0x40123456, ScreenFade.fade(0x80123456, 0.5f, false));
        assertEquals(0x00FFFFFF, ScreenFade.fade(0xFFFFFFFF, 0, false));
        assertEquals(0xFF123456, ScreenFade.fade(0xFF123456, 1, false));
    }

    /** Items and the player model: their colors are multiplied by their alpha, so they go down together. */
    @Test
    void premultipliedColorsGoDownWithIt() {
        assertEquals(0x80808080, ScreenFade.fade(0xFFFFFFFF, 0.5f, true));
        assertEquals(0x00000000, ScreenFade.fade(0xFFFFFFFF, 0, true));
    }

    @Test
    void outOfRangeOpacityIsClamped() {
        ScreenFade.begin(-1);
        assertEquals(0, ScreenFade.opacity());
        ScreenFade.begin(3);
        assertEquals(1, ScreenFade.opacity());
        ScreenFade.end();
        assertEquals(1, ScreenFade.opacity());
    }
}
