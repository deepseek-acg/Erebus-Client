package dev.erebus.client.gui.dropdown;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DropLayoutTest {
    @Test
    void everyPanelGetsAColumnWhileThereAreColumns() {
        assertArrayEquals(new int[]{0, 1, 2}, DropLayout.columns(new int[]{300, 100, 100}, 5));
    }

    /** The rest go under whatever column is shortest by then. */
    @Test
    void theRestGoUnderTheShortestColumn() {
        assertArrayEquals(new int[]{0, 1, 2, 2, 1}, DropLayout.columns(new int[]{300, 100, 60, 50, 40}, 3));
    }

    @Test
    void panelsThatFitKeepTheirHeight() {
        assertArrayEquals(new int[]{100, 50}, DropLayout.heights(new int[]{100, 50}, 300, 8, 60));
    }

    /** A long panel scrolls instead of pushing the ones below it off the screen. */
    @Test
    void aLongPanelLeavesRoomForTheOnesBelow() {
        int[] h = DropLayout.heights(new int[]{900, 200, 40}, 400, 8, 60);
        assertArrayEquals(new int[]{400 - 8 - 60 - 8 - 40, 60, 40}, h);
        assertTrue(h[0] + h[1] + h[2] + 16 <= 400);
    }
}
