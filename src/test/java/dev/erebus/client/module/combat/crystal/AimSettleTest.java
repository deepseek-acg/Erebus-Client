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
    void theArrivalTickIsNotOnTheServerYet() {
        AimSettle settle = new AimSettle();
        assertFalse(settle.ready(1), "not settled before the camera is at the view");
        settle.tick(true);
        assertFalse(settle.ready(1), "the tick the camera arrives, the server still has the rotation of the tick before");
        settle.tick(true);
        assertTrue(settle.ready(1), "one tick's rotation at the view has been sent: one tick of settle");
        assertFalse(settle.ready(2), "one sent tick must not satisfy two");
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
        assertFalse(settle.ready(1));
        settle.tick(true);
        assertTrue(settle.ready(1));
    }

    @Test
    void aFreshSpotStartsOver() {
        AimSettle settle = new AimSettle();
        settle.tick(true);
        settle.tick(true);
        settle.reset();
        assertFalse(settle.ready(1));
    }

    @Test
    void aReSolveOnTheSameViewKeepsTheCount() {
        assertTrue(AimSettle.sameView(10f, 20f, 10.4f, 20.3f), "half a degree apart is the same view");
        assertTrue(AimSettle.sameView(179.8f, 0f, -179.9f, 0f), "across the yaw wrap it is still the same view");
        assertFalse(AimSettle.sameView(10f, 20f, 11f, 20f), "a degree away is a new view to settle on");
        assertFalse(AimSettle.sameView(10f, 20f, 10f, 21f));
    }
}
