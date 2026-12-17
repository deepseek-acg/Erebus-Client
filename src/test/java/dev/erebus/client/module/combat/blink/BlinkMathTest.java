package dev.erebus.client.module.combat.blink;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlinkMathTest {
    @Test
    void sendsOnceTheThresholdIsReached() {
        assertFalse(BlinkMath.shouldSend(59, 60));
        assertTrue(BlinkMath.shouldSend(60, 60));
        assertTrue(BlinkMath.shouldSend(61, 60));
    }

    @Test
    void neverSendsAnEmptyQueue() {
        assertFalse(BlinkMath.shouldSend(0, 0));
        assertTrue(BlinkMath.shouldSend(1, 0));
    }
}
