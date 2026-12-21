package dev.erebus.client.input;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Who has the hands, and why a long hold (Crystal Aura's manual session) has to claim them on every tick. */
class InputLockTest {
    private final Object session = new Object();
    private final Object totem = new Object();
    private final Object third = new Object();

    @AfterEach
    void free() {
        InputLock.release(InputLock.holder());
    }

    @Test
    void handsTakenOverComeBackOnlyWithANewClaim() {
        assertTrue(InputLock.tryClaim(session));
        InputLock.take(totem);
        assertFalse(InputLock.tryClaim(session), "waits while another module has them");
        InputLock.release(totem);
        assertFalse(InputLock.heldByOther(session), "looks free to the session");
        assertTrue(InputLock.lost(session), "but they are nobody's, not the session's");
        assertTrue(InputLock.tryClaim(session));
        assertFalse(InputLock.tryClaim(third), "a third module waits again");
        assertSame(session, InputLock.holder());
    }

    @Test
    void onlyTheHolderReleases() {
        InputLock.tryClaim(session);
        InputLock.release(totem);
        assertSame(session, InputLock.holder());
    }
}
