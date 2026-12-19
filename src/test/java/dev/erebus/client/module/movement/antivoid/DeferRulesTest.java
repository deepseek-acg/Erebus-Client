package dev.erebus.client.module.movement.antivoid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.erebus.client.module.movement.antivoid.DeferRules.Act;
import dev.erebus.client.module.movement.antivoid.DeferRules.Decision;
import org.junit.jupiter.api.Test;

class DeferRulesTest {
    private static Decision decide(boolean voidAhead, boolean havePearl, boolean cooldown, boolean screen,
                                   boolean clutch, int ticksLeft, int throwTicks, boolean planReady) {
        return DeferRules.decide(voidAhead, havePearl, cooldown, screen, clutch, ticksLeft, throwTicks, planReady);
    }

    @Test
    void noVoidNoAct() {
        Decision d = decide(false, true, false, false, false, 20, 10, true);
        assertEquals(Act.NONE, d.act());
        assertNull(d.why());
    }

    @Test
    void noPearlSaysWhy() {
        Decision d = decide(true, false, false, false, false, 20, 10, true);
        assertEquals(Act.NONE, d.act());
        assertEquals("no pearl", d.why());
    }

    @Test
    void cooldownSaysWhy() {
        Decision d = decide(true, true, true, false, false, 20, 10, true);
        assertEquals(Act.NONE, d.act());
        assertEquals("pearl cooldown", d.why());
    }

    @Test
    void screenOpenNoThrow() {
        Decision d = decide(true, true, false, true, false, 20, 10, true);
        assertEquals(Act.NONE, d.act());
        assertEquals("screen open", d.why());
        // a screen also beats a missing pearl or cooldown: nothing can be clicked either way
        assertEquals("screen open", decide(true, false, true, true, false, 20, 10, true).why());
    }

    @Test
    void waitsForClutchUntilDeadline() {
        // Block Clutch is catching and the throw still lands with 3 ticks to spare: let Block Clutch have it
        Decision d = decide(true, true, false, false, true, 13, 10, true);
        assertEquals(Act.WAIT, d.act());
        assertEquals("waiting for clutch", d.why());
        // two ticks to spare is the deadline
        assertEquals(Act.THROW, decide(true, true, false, false, true, 12, 10, true).act());
    }

    @Test
    void throwsAtDeadlineEvenIfClutchCatching() {
        assertEquals(Act.THROW, decide(true, true, false, false, true, 11, 10, true).act());
        assertEquals(Act.THROW, decide(true, true, false, false, true, 10, 10, true).act());
    }

    @Test
    void waitsForThePlan() {
        Decision d = decide(true, true, false, false, false, 20, 10, false);
        assertEquals(Act.WAIT, d.act());
        assertEquals("planning", d.why());
    }

    @Test
    void throwsWhenClear() {
        Decision d = decide(true, true, false, false, false, 20, 10, true);
        assertEquals(Act.THROW, d.act());
        assertNull(d.why());
        // Block Clutch not catching: a ready plan throws at once, however much time is left
        assertEquals(Act.THROW, decide(true, true, false, false, false, 60, 10, true).act());
    }
}
