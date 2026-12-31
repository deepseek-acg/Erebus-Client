package dev.erebus.client.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: how long a run of anchors lasts after a click. */
class AnchorClicksTest {
    @Test
    void neverClicked() {
        assertFalse(AnchorClicks.inRun(Long.MIN_VALUE, 5));
    }

    @Test
    void lastsAWhileAfterTheClick() {
        assertTrue(AnchorClicks.inRun(1000, 1000));
        assertTrue(AnchorClicks.inRun(1000, 1000 + AnchorClicks.RUN_MS - 1));
        assertFalse(AnchorClicks.inRun(1000, 1000 + AnchorClicks.RUN_MS));
    }
}
