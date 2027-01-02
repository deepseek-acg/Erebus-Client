package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OwnSlotTest {
    private static final int SWORD = 0, CRYSTAL = 1, OBSIDIAN = 2, PEARL = 5, TOTEM = 8;
    private final OwnSlot own = new OwnSlot();

    /** A tick in which a module picks {@code slot} while {@code inHand} is in hand; its key is handled at the end. */
    private void pick(int inHand, int slot) {
        own.tick(inHand, false);
        own.pick(inHand, slot);
    }

    @Test
    void aPickIsNotThePlayersSlot() {
        pick(SWORD, CRYSTAL);
        own.tick(CRYSTAL, false);
        assertEquals(SWORD, own.slot(CRYSTAL));
        assertTrue(own.picked(CRYSTAL));
    }

    @Test
    void theSlotStillInHandWhileAPicksKeyWaitsIsNotThePlayersEither() {
        pick(SWORD, CRYSTAL);
        // the aura goes from its crystal to obsidian, and in the same tick Anti D-Tap takes over and asks
        pick(CRYSTAL, OBSIDIAN);
        assertEquals(SWORD, own.slot(CRYSTAL));
        own.pick(CRYSTAL, TOTEM);
        own.tick(TOTEM, false);
        assertEquals(SWORD, own.slot(TOTEM));
    }

    @Test
    void aPickMadeBetweenTicksStaysAPick() {
        // a key that turns a module on or off comes in before the tick begins, and the slot key it presses waits
        own.tick(SWORD, false);
        own.pick(SWORD, CRYSTAL);
        own.tick(SWORD, true);
        own.tick(CRYSTAL, false);
        assertEquals(SWORD, own.slot(CRYSTAL));
        assertTrue(own.picked(CRYSTAL));
    }

    @Test
    void aSlotThePlayerPicksIsTheirs() {
        pick(SWORD, CRYSTAL);
        own.tick(CRYSTAL, false);
        own.tick(PEARL, false);
        assertEquals(PEARL, own.slot(PEARL));
        assertFalse(own.picked(PEARL));
        // also when they go to the slot a module had picked
        own.tick(CRYSTAL, false);
        assertEquals(CRYSTAL, own.slot(CRYSTAL));
        assertFalse(own.picked(CRYSTAL));
    }

    @Test
    void aPickWhoseKeyIsNeverHandledIsForgotten() {
        pick(SWORD, CRYSTAL);
        own.tick(SWORD, false); // a menu opened over it
        own.tick(CRYSTAL, false);
        assertEquals(CRYSTAL, own.slot(CRYSTAL), "the player's own pick, a tick later");
    }

    @Test
    void nothingIsKnownBeforeTheFirstSlot() {
        assertEquals(PEARL, own.slot(PEARL));
        assertEquals(-1, new OwnSlot().slot(-1));
    }
}
