package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LentHandTest {
    private static final int SWORD = 0, CRYSTAL = 1, PEARL = 5, TOTEM = 8;

    @Test
    void ourOwnSlotIsNotLent() {
        assertFalse(LentHand.lent(CRYSTAL, CRYSTAL, true, true, true));
        assertFalse(LentHand.lent(TOTEM, -1, true, true, true), "nothing was picked, so nothing can be lent");
    }

    @Test
    void aTotemAnotherModuleHoldsIsNotThePlayersPick() {
        assertTrue(LentHand.lent(TOTEM, CRYSTAL, true, false, true));
    }

    @Test
    void theKeyThatGivesTheSlotBackIsStillToBeHandled() {
        // the other module let go of the hands this very tick, its key is handled later in it
        assertTrue(LentHand.lent(TOTEM, CRYSTAL, false, true, false));
    }

    @Test
    void aSlotAnotherModuleLeftInHandIsNotThePlayersPickEither() {
        // it gave back the player's sword, or its own swap back waits for a third module
        assertTrue(LentHand.lent(SWORD, CRYSTAL, false, false, true));
        assertTrue(LentHand.lent(TOTEM, CRYSTAL, false, false, true));
    }

    @Test
    void aSlotThePlayerPickedIsTheirs() {
        assertFalse(LentHand.lent(PEARL, CRYSTAL, false, false, false));
    }

    @Test
    void whoTakesTheHandsGivesBackThePlayersSlotAndNotTheBorrowedOne() {
        assertEquals(SWORD, LentHand.giveBack(true, false, CRYSTAL, SWORD));
    }

    @Test
    void freeHandsGiveBackWhatWasInThem() {
        assertEquals(CRYSTAL, LentHand.giveBack(false, false, CRYSTAL, SWORD));
    }

    @Test
    void aSwapBackStillOnItsWayIsNotTheSlotToReturnTo() {
        // a key pressed right after a module's throw: its item is in hand until the swap back's key is handled
        assertEquals(0, LentHand.giveBack(false, true, 4, 0));
        assertEquals(4, LentHand.giveBack(false, false, 4, 0));
    }
}
