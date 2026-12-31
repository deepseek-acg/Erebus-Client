package dev.erebus.arena.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SwordBackTest {
    private final SwordBack back = new SwordBack();

    private boolean after(int ticks, boolean handsFree, boolean sword) {
        boolean due = false;
        for (int i = 0; i < ticks; i++) due = back.tick(handsFree, sword);
        return due;
    }

    @Test
    void comesBackOnceTheHandsHaveBeenFreeForAWhile() {
        assertFalse(after(SwordBack.WAIT - 1, true, false));
        assertTrue(after(1, true, false));
    }

    @Test
    void aModuleUsingTheHandsStartsTheWaitOver() {
        after(SwordBack.WAIT - 1, true, false);
        assertFalse(after(1, false, false));
        assertFalse(after(SwordBack.WAIT - 1, true, false));
        assertTrue(after(1, true, false));
    }

    @Test
    void theSwordInHandNeedsNothing() {
        assertFalse(after(100, true, true));
    }

    @Test
    void waitsAgainAfterEachPress() {
        assertTrue(after(SwordBack.WAIT, true, false));
        assertFalse(after(1, true, false));
    }
}
