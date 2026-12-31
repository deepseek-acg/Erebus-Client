package dev.erebus.arena;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LedgerTest {
    private final Ledger ledger = new Ledger();

    @Test
    void theOthersDamageIsDealtAndTaken() {
        ledger.hurt(0, 1, 4);
        ledger.hurt(0, 1, 2.5f);
        assertEquals(6.5f, ledger.dealt(1));
        assertEquals(6.5f, ledger.taken(0));
        assertEquals(0, ledger.self(0));
        assertEquals(0, ledger.dealt(0));
    }

    @Test
    void yourOwnBlastIsSelfAndTakenNeverDealt() {
        ledger.hurt(1, 1, 3);
        assertEquals(3, ledger.self(1));
        assertEquals(3, ledger.taken(1));
        assertEquals(0, ledger.dealt(1));
    }

    @Test
    void aFallIsOnlyTaken() {
        ledger.hurt(0, Ledger.NOBODY, 5);
        assertEquals(5, ledger.taken(0));
        assertEquals(0, ledger.self(0));
        assertEquals(0, ledger.dealt(1));
    }

    @Test
    void clearForgetsEverything() {
        ledger.hurt(0, 1, 4);
        ledger.hurt(1, 1, 4);
        ledger.clear();
        for (int who = 0; who < 2; who++) {
            assertEquals(0, ledger.dealt(who));
            assertEquals(0, ledger.taken(who));
            assertEquals(0, ledger.self(who));
        }
    }
}
