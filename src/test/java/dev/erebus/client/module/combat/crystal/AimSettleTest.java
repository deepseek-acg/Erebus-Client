package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AimSettleTest {
    @Test
    void noSettleIsAlwaysReady() {
        AimSettle settle = new AimSettle();
        assertTrue(settle.ready(0), "0 must click without waiting");
    }

    @Test
    void oneTickAtTheViewSettles() {
        AimSettle settle = new AimSettle();
        assertFalse(settle.ready(1), "not settled before the camera is at the view");
        settle.tick(true);
        assertTrue(settle.ready(1), "one tick at the view is one tick of settle");
        assertFalse(settle.ready(2), "one tick must not satisfy two");
        settle.tick(true);
        assertTrue(settle.ready(2));
    }

    @Test
    void leavingTheViewStartsOver() {
        AimSettle settle = new AimSettle();
        settle.tick(true);
        settle.tick(true);
        settle.tick(false);
        assertFalse(settle.ready(1), "a tick off the view resets the settle");
        settle.tick(true);
        assertTrue(settle.ready(1));
    }

    @Test
    void aFreshSpotStartsOver() {
        AimSettle settle = new AimSettle();
        settle.tick(true);
        settle.reset();
        assertFalse(settle.ready(1));
    }
}
