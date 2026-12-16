package dev.erebus.client.module.combat.knockbackdelay;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure single-task hold rules for KnockbackDelay: fixed deadline, one task, take and drop. */
class InboundHoldTest {
    @Test
    void startHoldsOneTaskWithAFixedDeadline() {
        InboundHold<String> hold = new InboundHold<>();
        long releaseAt = 100_000_000L;
        assertTrue(hold.start("velocity", releaseAt));
        assertFalse(hold.start("second-velocity", 999_000_000L));
        assertEquals("velocity", hold.holding() ? "velocity" : null);
        assertTrue(hold.holding());
        assertTrue(hold.full());
        assertEquals(1, hold.size());
        assertEquals(releaseAt, hold.releaseAtNanos());
        assertFalse(hold.due(releaseAt - 1));
        assertTrue(hold.due(releaseAt));
        assertEquals("velocity", hold.take());
        assertFalse(hold.holding());
        assertEquals(0, hold.size());
        assertNull(hold.take());
    }

    @Test
    void startRejectsNullAndAllowsANewHoldAfterTake() {
        InboundHold<String> hold = new InboundHold<>();
        assertFalse(hold.start(null, 50));
        assertFalse(hold.holding());
        assertTrue(hold.start("first", 50));
        assertEquals("first", hold.take());
        assertTrue(hold.start("second", 100));
        assertTrue(hold.due(100));
        assertEquals("second", hold.take());
    }

    @Test
    void replaceKeepsTheDeadlineAndTheNewerTask() {
        InboundHold<String> hold = new InboundHold<>();
        assertFalse(hold.replace("velocity", 50));
        assertTrue(hold.start("old-velocity", 200));
        assertTrue(hold.replace("new-velocity", 200));
        assertFalse(hold.replace(null, 200));
        assertEquals("new-velocity", hold.take());
        assertFalse(hold.holding());
    }

    @Test
    void dropClearsTheTaskWithoutReplay() {
        InboundHold<String> hold = new InboundHold<>();
        assertTrue(hold.start("velocity", 50));
        hold.drop();
        assertFalse(hold.holding());
        assertFalse(hold.full());
        assertFalse(hold.due(100));
        assertEquals(0, hold.size());
        assertNull(hold.take());
    }
}
