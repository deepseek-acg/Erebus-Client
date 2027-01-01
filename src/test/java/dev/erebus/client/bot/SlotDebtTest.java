package dev.erebus.client.bot;

import dev.erebus.client.bot.SlotDebt.Act;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: when the sword comes back after another module took the hands with our pearl in them. */
class SlotDebtTest {
    private static final int PEARL = 4;

    @Test
    void paidOnceNothingIsInTheWay() {
        assertEquals(Act.PAY, SlotDebt.next(PEARL, PEARL, true, false, false));
    }

    @Test
    void waitsWhileAnotherModuleHasTheHands() {
        assertEquals(Act.WAIT, SlotDebt.next(PEARL, PEARL, false, false, false));
    }

    @Test
    void waitsForTheScreenToClose() {
        assertEquals(Act.WAIT, SlotDebt.next(PEARL, PEARL, true, true, false));
    }

    @Test
    void waitsForAPressStillToBeRead() {
        assertEquals(Act.WAIT, SlotDebt.next(PEARL, PEARL, true, false, true));
    }

    @Test
    void anotherSlotEndsIt() {
        assertEquals(Act.FORGET, SlotDebt.next(2, PEARL, true, false, false));
        assertEquals(Act.FORGET, SlotDebt.next(2, PEARL, false, true, true), "whoever has the hands picked it");
    }

    @Test
    void nothingPickedNothingOwed() {
        assertEquals(Act.FORGET, SlotDebt.next(2, -1, true, false, false));
        assertEquals(Act.FORGET, SlotDebt.next(-1, -1, true, false, false), "no player any more");
    }
}
