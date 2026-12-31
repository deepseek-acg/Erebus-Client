package dev.erebus.client.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: how long an attack lasts after a click. */
class AttacksTest {
    @Test
    void neverClicked() {
        assertFalse(Attacks.inRun(Long.MIN_VALUE, 5));
    }

    @Test
    void lastsAWhileAfterTheClick() {
        assertTrue(Attacks.inRun(1000, 1000));
        assertTrue(Attacks.inRun(1000, 1000 + Attacks.RUN_MS - 1));
        assertFalse(Attacks.inRun(1000, 1000 + Attacks.RUN_MS));
    }
}
