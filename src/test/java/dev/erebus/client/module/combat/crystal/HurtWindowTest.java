package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the hurt window arithmetic. */
class HurtWindowTest {
    @Test
    void freshVersusInWindow() {
        HurtWindow w = new HurtWindow(110, 12f);
        assertTrue(w.freshAt(110));
        assertFalse(w.freshAt(109));
        assertEquals(30f, w.applied(30, 110));
        assertEquals(18f, w.applied(30, 105), 1e-6);
    }

    @Test
    void belowLastHurtDoesNothing() {
        HurtWindow w = new HurtWindow(110, 12f);
        assertEquals(0f, w.applied(12, 100));
        assertEquals(0f, w.applied(5, 100));
    }

    @Test
    void unknownLastHurtIsZero() {
        HurtWindow w = new HurtWindow(110, Float.NaN);
        assertEquals(0f, w.applied(50, 100));
        assertEquals(50f, w.applied(50, 120));
    }

    @Test
    void noneIsAlwaysFresh() {
        assertTrue(HurtWindow.NONE.freshAt(Integer.MIN_VALUE));
        assertEquals(7f, HurtWindow.NONE.applied(7, 0));
    }
}
