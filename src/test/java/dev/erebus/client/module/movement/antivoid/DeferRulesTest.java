package dev.erebus.client.module.movement.antivoid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.erebus.client.module.movement.antivoid.DeferRules.Act;
import dev.erebus.client.module.movement.antivoid.DeferRules.Decision;
import org.junit.jupiter.api.Test;

class DeferRulesTest {
    private static Decision decide(boolean voidAhead, boolean havePearl, boolean cooldown, boolean screen,
                                   boolean clutch, boolean landsLater, boolean planReady) {
        return DeferRules.decide(voidAhead, havePearl, cooldown, screen, clutch, false, landsLater, planReady);
    }

    @Test
    void noVoidNoAct() {
        Decision d = decide(false, true, false, false, false, true, true);
        assertEquals(Act.NONE, d.act());
        assertNull(d.why());
    }

    @Test
    void noPearlSaysWhy() {
        Decision d = decide(true, false, false, false, false, true, true);
        assertEquals(Act.NONE, d.act());
        assertEquals("no pearl", d.why());
    }

    @Test
    void cooldownSaysWhy() {
        Decision d = decide(true, true, true, false, false, true, true);
        assertEquals(Act.NONE, d.act());
        assertEquals("pearl cooldown", d.why());
    }

    @Test
    void screenOpenNoThrow() {
        Decision d = decide(true, true, false, true, false, true, true);
        assertEquals(Act.NONE, d.act());
        assertEquals("screen open", d.why());
        // a screen also beats a missing pearl or cooldown: nothing can be clicked either way
        assertEquals("screen open", decide(true, false, true, true, false, true, true).why());
    }

    @Test
    void waitsForClutchUntilDeadline() {
        // Block Clutch is catching and the pearl would still land a little later: let Block Clutch have it
        Decision d = decide(true, true, false, false, true, true, true);
        assertEquals(Act.WAIT, d.act());
        assertEquals("waiting for clutch", d.why());
        // it would not: now or never, however far the void still is
        assertEquals(Act.THROW, decide(true, true, false, false, true, false, true).act());
    }

    @Test
    void waitsWhileYouCanSteerBack() {
        Decision d = DeferRules.decide(true, true, false, false, false, true, true, true);
        assertEquals(Act.WAIT, d.act());
        assertEquals("you can still land", d.why());
        assertEquals(Act.THROW, DeferRules.decide(true, true, false, false, false, true, false, true).act());
    }

    @Test
    void waitsForThePlan() {
        Decision d = decide(true, true, false, false, false, true, false);
        assertEquals(Act.WAIT, d.act());
        assertEquals("planning", d.why());
    }

    @Test
    void throwsWhenClear() {
        Decision d = decide(true, true, false, false, false, true, true);
        assertEquals(Act.THROW, d.act());
        assertNull(d.why());
        // Block Clutch not catching: a ready plan throws at once, however much time is left
        assertEquals(Act.THROW, decide(true, true, false, false, false, true, true).act());
    }
}
