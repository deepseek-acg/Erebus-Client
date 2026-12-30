package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeldKeysTest {
    private final HeldKeys keys = new HeldKeys();

    private void ticks(int n, boolean system) {
        for (int i = 0; i < n; i++) keys.tick(code -> system);
    }

    @Test
    void theWindowSystemIsBelievedOnAComputer() {
        keys.sent(1, true);
        ticks(1, true);
        assertEquals(HeldKeys.Trust.SYSTEM, keys.trust());
        // a release that never reached the game must not leave the button held
        ticks(50, false);
        assertFalse(keys.held(1, false));
        assertTrue(keys.held(1, true));
    }

    @Test
    void pressesCountWhenTheWindowSystemIsBlind() {
        keys.sent(1, true);
        ticks(HeldKeys.PATIENCE - 1, false);
        assertFalse(keys.held(1, false));
        ticks(1, false);
        assertTrue(keys.held(1, false));
        assertFalse(keys.held(2, false));
        keys.sent(1, false);
        assertFalse(keys.held(1, false));
        // known from now on: the next press counts at once
        keys.sent(2, true);
        assertTrue(keys.held(2, false));
    }

    @Test
    void shortTapsProveNothing() {
        for (int i = 0; i < 20; i++) {
            keys.sent(1, true);
            ticks(1, false);
            keys.sent(1, false);
            ticks(1, false);
        }
        assertEquals(HeldKeys.Trust.UNKNOWN, keys.trust());
    }

    @Test
    void oneRightAnswerRestoresTrust() {
        keys.sent(1, true);
        ticks(HeldKeys.PATIENCE, false);
        assertEquals(HeldKeys.Trust.PRESSES, keys.trust());
        ticks(1, true);
        assertEquals(HeldKeys.Trust.SYSTEM, keys.trust());
    }

    @Test
    void repeatedPressesDoNotStartOver() {
        keys.sent(1, true);
        ticks(2, false);
        keys.sent(1, true); // a key repeat
        ticks(1, false);
        assertTrue(keys.held(1, false));
    }

    @Test
    void losingTheFocusLetsGo() {
        keys.sent(1, true);
        ticks(HeldKeys.PATIENCE, false);
        keys.clear();
        assertFalse(keys.held(1, false));
        assertFalse(keys.pressed(1));
    }
}
